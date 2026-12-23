#!/usr/bin/env python3
"""Deterministic iOS xcstrings -> Android strings/plurals importer.

Standard-library-only converter for the frozen Bochoy Grinder iOS catalog.
Generates:
  - app/src/main/res/values/strings.xml          (English default)
  - app/src/main/res/values-zh-rCN/strings.xml   (Simplified Chinese)
  - docs/reference/ios/localization-map.json     (original -> Android key map)

Usage:
  python3 tools/import_localization.py
  python3 tools/import_localization.py --source /path/to/Localizable.xcstrings \
      --res-dir /path/to/app/src/main/res --map-out /path/to/localization-map.json
  python3 tools/import_localization.py --check
  python3 tools/import_localization.py --aapt2 ~/Library/Android/sdk/build-tools/36.0.0/aapt2
"""

from __future__ import annotations

import argparse
import dataclasses
import hashlib
import json
import re
import shutil
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path
from typing import Any

REPO_ROOT = Path(__file__).resolve().parents[1]
DEFAULT_SOURCE = (
    REPO_ROOT.parent / "bochoy-grinder-ios" / "BochoyGrinder" / "Localizable.xcstrings"
)
DEFAULT_RES_DIR = REPO_ROOT / "app" / "src" / "main" / "res"
DEFAULT_MAP_OUT = REPO_ROOT / "docs" / "reference" / "ios" / "localization-map.json"
DEFAULT_BASELINE = REPO_ROOT / "docs" / "reference" / "BASELINE.md"

PLURAL_ORDER = ("zero", "one", "two", "few", "many", "other")
VALID_PLURALS = frozenset(PLURAL_ORDER)

# iOS / C printf specifier: optional N$, flags, width, precision, length modifier, conversion.
PRINTF_RE = re.compile(
    r"%(?:(?P<pos>\d+)\$)?(?P<flags>[-+ #0']*)?(?P<width>\d+|\*)?"
    r"(?:\.(?P<prec>\d+|\*))?(?P<len>hh|h|ll|l|q|z|t|j|L)?"
    r"(?P<conv>[@diuoxXfFeEgGaAcCsSp%])"
)

# Map C/ObjC conversions to java.util.Formatter conversions supported by Android.
CONVERSION_MAP = {
    "@": "s",
    "s": "s",
    "S": "s",
    "p": "s",
    "d": "d",
    "i": "d",
    "u": "d",
    "o": "o",
    "x": "x",
    "X": "X",
    "f": "f",
    "F": "f",
    "e": "e",
    "E": "E",
    "g": "g",
    "G": "G",
    "a": "a",
    "A": "A",
    "c": "c",
    "C": "c",
}

NAMING_RULES = [
    "Strip printf format tokens (e.g. %lld, %1$lld, %@) from the xcstrings key.",
    "Insert underscores at camelCase/PascalCase and acronym boundaries.",
    "Replace runs of dots, spaces, hyphens, and other non-alphanumeric characters with a single underscore.",
    "Trim leading/trailing underscores, collapse repeated underscores, and lowercase.",
    "Prefix 'str_' if the result is empty or starts with a digit; fail on any name collision.",
]

PLACEHOLDER_RULES = {
    "%@ / %s": "%N$s (1-based positional string argument)",
    "%lld / %ld / %d / %i / %u": "%N$d (1-based positional integer argument)",
    "explicit %N$...": "preserves explicit argument index N",
    "implicit specifiers": "numbered sequentially %1$..., %2$..., ... in order of appearance",
    "literal % without placeholders": 'kept as single % with formatted="false" so getString() does not show %%',
}

# The pinned catalog retains unused legacy/placeholder keys. ADR 0019 removes the reconnect
# prompt from Android, so its copy must not be reintroduced merely because it remains in xcstrings.
OMITTED_IOS_KEYS = {
    "placeholder.m0": "Unused milestone placeholder; no Android UI references it.",
    "placeholder.m2": "Unused milestone placeholder; no Android UI references it.",
    "reconnect.connectAll": "Unused after ADR 0019 removed the automatic reconnect prompt.",
    "reconnect.description": "Unused after ADR 0019 removed the automatic reconnect prompt.",
    "reconnect.ignore": "Unused after ADR 0019 removed the automatic reconnect prompt.",
    "reconnect.note": "Unused after ADR 0019 removed the automatic reconnect prompt.",
    "reconnect.title": "Unused after ADR 0019 removed the automatic reconnect prompt.",
}

# Android platform behavior has no corresponding xcstrings entry. Keep these resources explicit
# so generation remains deterministic without dropping accessibility or permission feedback.
ANDROID_PLATFORM_STRINGS = (
    ("drinks_move_up", "Move up", "上移", "TalkBack action for moving a drink up."),
    ("drinks_move_down", "Move down", "下移", "TalkBack action for moving a drink down."),
    (
        "notification_permission_denied",
        "Notifications are disabled. Grinding can continue, but the session notification may not be visible.",
        "通知权限未开启。研磨可继续，但前台会话通知可能不可见。",
        "Android notification-permission feedback; grinding is not blocked.",
    ),
    (
        "session_background_permission_denied",
        "Nearby Devices permission was denied. The session can continue, but Android may stop it in the background.",
        "附近设备权限被拒绝。会话可继续，但退到后台后 Android 可能将其停止。",
        "Android nearby-devices/background lifecycle feedback.",
    ),
)


@dataclasses.dataclass(frozen=True)
class FormatArg:
    index: int
    android_type: str
    source_specifiers: tuple[str, ...]

    def to_dict(self) -> dict[str, Any]:
        return {
            "index": self.index,
            "androidType": self.android_type,
            "androidSpecifier": f"%{self.index}${self.android_type}",
            "sourceSpecifiers": list(self.source_specifiers),
        }


@dataclasses.dataclass
class ConvertedValue:
    raw_text: str
    xml_text: str
    args: list[FormatArg]
    formatted: bool


@dataclasses.dataclass
class Resource:
    name: str
    kind: str  # "string" | "plurals"
    origin: str  # "xcstrings" | "android-app-identity"
    xcstrings_key: str | None
    # locale -> (ConvertedValue for string, or {quantity: ConvertedValue} for plurals)
    values: dict[str, Any]
    notes: list[str] = dataclasses.field(default_factory=list)

    def argument_signature(self, locale: str) -> dict[int, str]:
        val = self.values[locale]
        if self.kind == "string":
            return {a.index: a.android_type for a in val.args}
        signature: dict[int, str] = {}
        for item in val.values():
            for arg in item.args:
                signature[arg.index] = arg.android_type
        return signature


def sanitize_resource_name(key: str) -> str:
    """Deterministically convert an xcstrings key into a valid Android resource name."""
    without_formats = PRINTF_RE.sub(" ", key)
    camel_split = re.sub(r"([a-z0-9])([A-Z])", r"\1_\2", without_formats)
    acronym_split = re.sub(r"([A-Z]+)([A-Z][a-z])", r"\1_\2", camel_split)
    underscored = re.sub(r"[^a-zA-Z0-9]+", "_", acronym_split)
    collapsed = re.sub(r"_+", "_", underscored).strip("_").lower()
    if not collapsed or not collapsed[0].isalpha():
        collapsed = f"str_{collapsed}"
    return collapsed


def _next_implicit_index(used: dict[int, list[str]], start: int) -> int:
    idx = start
    while idx in used:
        idx += 1
    return idx


def convert_printf(value: str) -> tuple[str, list[FormatArg], bool, list[str]]:
    """Convert iOS printf specifiers to positional Android specifiers.

    Returns (converted_raw_text, args, formatted, notes).
    """
    notes: list[str] = []
    used: dict[int, list[str]] = {}
    parts: list[str] = []
    last_end = 0
    next_implicit = 1
    real_args = 0

    for match in PRINTF_RE.finditer(value):
        literal = value[last_end : match.start()]
        parts.append(literal)
        last_end = match.end()

        conv = match.group("conv")
        if conv == "%":
            parts.append("%%")
            continue

        real_args += 1
        android_conv = CONVERSION_MAP[conv]
        pos = match.group("pos")
        if pos is not None:
            index = int(pos)
            if index < 1:
                raise ValueError(f"Invalid positional index in specifier {match.group(0)!r}")
        else:
            index = _next_implicit_index(used, next_implicit)
            next_implicit = index + 1

        used.setdefault(index, []).append(match.group(0))

        # Preserve flags/width/precision only when valid in java.util.Formatter.
        flags = match.group("flags") or ""
        if "'" in flags:
            flags = flags.replace("'", ",")
            notes.append(f"Replaced POSIX grouping flag in {match.group(0)!r} with Java ',' flag.")
        if "#" in flags and android_conv in {"d", "s", "c"}:
            flags = flags.replace("#", "")
            notes.append(f"Dropped unsupported '#' flag for %{android_conv} from {match.group(0)!r}.")
        width = match.group("width") or ""
        prec = match.group("prec")
        precision = f".{prec}" if prec is not None else ""
        parts.append(f"%{index}${flags}{width}{precision}{android_conv}")

    parts.append(value[last_end:])
    converted = "".join(parts)

    if real_args == 0:
        # No format arguments: any '%' (raw or '%%') must render literally via getString().
        if "%" in converted:
            collapsed = converted.replace("%%", "%")
            if "%%" in converted:
                notes.append("Collapsed '%%' to '%' on non-format string with formatted=\"false\".")
            return collapsed, [], False, notes
        return converted, [], True, notes

    # Formatted string: escape any raw '%' outside valid specifiers so String.format is safe.
    rebuilt: list[str] = []
    cursor = 0
    for match in PRINTF_RE.finditer(converted):
        segment = converted[cursor : match.start()]
        if "%" in segment:
            segment = segment.replace("%", "%%")
            notes.append("Escaped literal '%' as '%%' inside formatted string.")
        rebuilt.append(segment)
        rebuilt.append(match.group(0))
        cursor = match.end()
    tail = converted[cursor:]
    if "%" in tail:
        tail = tail.replace("%", "%%")
        notes.append("Escaped trailing literal '%' as '%%' inside formatted string.")
    rebuilt.append(tail)

    args = [
        FormatArg(index=idx, android_type=types[-1], source_specifiers=tuple(types))
        for idx, types in sorted(used.items())
    ]
    # Verify no index was assigned conflicting conversions.
    seen_types: dict[int, str] = {}
    for match in PRINTF_RE.finditer(converted):
        if match.group("conv") == "%":
            continue
        m_pos = re.match(r"%(\d+)\$", match.group(0))
        if m_pos:
            idx = int(m_pos.group(1))
            conv = match.group(0)[-1]
            if idx in seen_types and seen_types[idx] != conv:
                raise ValueError(
                    f"Conflicting conversions for argument {idx}: {seen_types[idx]} vs {conv}"
                )
            seen_types[idx] = conv

    return "".join(rebuilt), args, True, notes


def escape_android_xml(text: str) -> str:
    """Escape text for an Android <string>/<item> body (XML + aapt2 rules)."""
    out: list[str] = []
    for i, ch in enumerate(text):
        if ch == "\\":
            out.append("\\\\")
        elif ch == "\n":
            out.append("\\n")
        elif ch == "\r":
            out.append("\\r")
        elif ch == "\t":
            out.append("\\t")
        elif ch == "&":
            out.append("&amp;")
        elif ch == "<":
            out.append("&lt;")
        elif ch == ">":
            out.append("&gt;")
        elif ch == '"':
            out.append('\\"')
        elif ch == "'":
            out.append("\\'")
        elif ch in ("@", "?") and i == 0:
            # Prevent aapt2 from treating leading '@' or '?' as a resource reference.
            out.append("\\" + ch)
        else:
            out.append(ch)
    return "".join(out)


def make_converted(raw: str) -> tuple[ConvertedValue, list[str]]:
    converted_raw, args, formatted, notes = convert_printf(raw)
    return (
        ConvertedValue(
            raw_text=converted_raw,
            xml_text=escape_android_xml(converted_raw),
            args=args,
            formatted=formatted,
        ),
        notes,
    )


def read_existing_app_name(xml_path: Path) -> str | None:
    """Read an existing app_name from strings.xml if present so we never duplicate/clobber it."""
    if not xml_path.is_file():
        return None
    try:
        root = ET.parse(xml_path).getroot()
    except ET.ParseError:
        return None
    for elem in root.findall("string"):
        if elem.get("name") == "app_name" and elem.text is not None:
            return elem.text
    return None


def read_baseline_commit(baseline_path: Path = DEFAULT_BASELINE) -> str | None:
    if not baseline_path.is_file():
        return None
    match = re.search(
        r"iOS commit:\s*`([0-9a-f]{40})`", baseline_path.read_text(encoding="utf-8")
    )
    return match.group(1) if match else None


def extract_string_unit(loc: dict[str, Any], key: str, locale: str) -> str:
    unit = loc.get("stringUnit")
    if not isinstance(unit, dict) or "value" not in unit:
        raise ValueError(f"Expected stringUnit for key {key!r} locale {locale!r}")
    state = unit.get("state")
    if state not in (None, "translated", "needs_review"):
        raise ValueError(f"Unexpected stringUnit state {state!r} for {key!r} ({locale})")
    return str(unit["value"])


def build_resources(
    catalog: dict[str, Any],
    *,
    default_locale: str,
    zh_locale: str,
    res_dir: Path,
    zh_res_dirname: str,
    app_name_en: str,
    app_name_zh: str,
) -> tuple[list[Resource], list[str], list[str]]:
    strings = catalog.get("strings")
    if not isinstance(strings, dict):
        raise ValueError("xcstrings root is missing a 'strings' object")

    locales = (default_locale, zh_locale)
    resources: list[Resource] = []
    adaptations: list[str] = []
    anomalies: list[str] = []
    seen_names: dict[str, str] = {}

    def register_name(name: str, origin_key: str) -> None:
        if name in seen_names:
            raise ValueError(
                f"Resource name collision: {origin_key!r} and {seen_names[name]!r} -> {name!r}"
            )
        seen_names[name] = origin_key

    for key in sorted(strings.keys()):
        if key in OMITTED_IOS_KEYS:
            adaptations.append(f"{key}: omitted from Android resources. {OMITTED_IOS_KEYS[key]}")
            continue
        entry = strings[key]
        locs = entry.get("localizations", {})
        missing = [loc for loc in locales if loc not in locs]
        if missing:
            raise ValueError(f"Key {key!r} is missing localizations for: {', '.join(missing)}")

        name = sanitize_resource_name(key)
        register_name(name, key)

        plural_maps: dict[str, dict[str, str] | None] = {}
        for loc in locales:
            variations = locs[loc].get("variations")
            if variations is not None:
                if set(variations.keys()) != {"plural"}:
                    raise ValueError(
                        f"Unsupported variation kinds {sorted(variations.keys())} for {key!r} ({loc})"
                    )
                pmap: dict[str, str] = {}
                for quantity, qval in variations["plural"].items():
                    if quantity not in VALID_PLURALS:
                        raise ValueError(f"Unknown plural category {quantity!r} for {key!r} ({loc})")
                    pmap[quantity] = extract_string_unit(qval, key, loc)
                plural_maps[loc] = pmap
            else:
                plural_maps[loc] = None

        is_plural = any(pmap is not None for pmap in plural_maps.values())
        notes: list[str] = []

        if is_plural:
            quantities = set().union(*(pmap.keys() for pmap in plural_maps.values() if pmap))
            quantities.add("other")
            ordered_quantities = [q for q in PLURAL_ORDER if q in quantities]
            values: dict[str, dict[str, ConvertedValue]] = {}
            for loc in locales:
                pmap = plural_maps[loc]
                loc_items: dict[str, ConvertedValue] = {}
                if pmap is None:
                    raw_single = extract_string_unit(locs[loc], key, loc)
                    conv, conv_notes = make_converted(raw_single)
                    loc_items["other"] = conv
                    notes.extend(f"[{loc}] {n}" for n in conv_notes)
                    adaptations.append(
                        f"{key} ({name}) [{loc}]: plain xcstrings stringUnit mapped to "
                        f"<item quantity=\"other\"> because the key is plural in another locale "
                        f"and CLDR Chinese has only the 'other' plural category."
                    )
                else:
                    for q in ordered_quantities:
                        if q not in pmap:
                            raise ValueError(
                                f"Plural key {key!r} ({loc}) is missing category {q!r}"
                            )
                        conv, conv_notes = make_converted(pmap[q])
                        loc_items[q] = conv
                        notes.extend(f"[{loc}:{q}] {n}" for n in conv_notes)
                values[loc] = loc_items

            # Every plural item in every locale must expose the same argument signature.
            ref_sig: dict[int, str] | None = None
            for loc in locales:
                for q, item in values[loc].items():
                    sig = {a.index: a.android_type for a in item.args}
                    if not item.formatted:
                        raise ValueError(
                            f"Plural item {key!r} ({loc}:{q}) has literal '%' but no arguments"
                        )
                    if ref_sig is None:
                        ref_sig = sig
                    elif sig != ref_sig:
                        raise ValueError(
                            f"Plural argument mismatch for {key!r} at {loc}:{q}: {sig} != {ref_sig}"
                        )

            resources.append(
                Resource(
                    name=name,
                    kind="plurals",
                    origin="xcstrings",
                    xcstrings_key=key,
                    values=values,
                    notes=notes,
                )
            )
        else:
            string_values: dict[str, ConvertedValue] = {}
            for loc in locales:
                raw = extract_string_unit(locs[loc], key, loc)
                conv, conv_notes = make_converted(raw)
                string_values[loc] = conv
                notes.extend(f"[{loc}] {n}" for n in conv_notes)
                if not conv.formatted:
                    adaptations.append(
                        f"{key} ({name}) [{loc}]: literal '%' without placeholders -> "
                        f"emitted formatted=\"false\" so getString() renders a single '%'."
                    )

            ref_sig = {a.index: a.android_type for a in string_values[default_locale].args}
            zh_sig = {a.index: a.android_type for a in string_values[zh_locale].args}
            if ref_sig != zh_sig:
                raise ValueError(
                    f"Placeholder mismatch for {key!r}: {default_locale}={ref_sig}, {zh_locale}={zh_sig}"
                )

            resources.append(
                Resource(
                    name=name,
                    kind="string",
                    origin="xcstrings",
                    xcstrings_key=key,
                    values=string_values,
                    notes=notes,
                )
            )

    # Record source-level observations that callers should know about.
    for key in sorted(strings.keys()):
        locs = strings[key]["localizations"]
        for loc in locales:
            loc_obj = locs[loc]
            if "stringUnit" in loc_obj:
                raw = loc_obj["stringUnit"]["value"]
                if re.search(r"\b\w+\(s\)", raw):
                    anomalies.append(
                        f"{key} [{loc}]: uses parenthetical pluralization {raw!r} as a plain string, "
                        "preserved as <string> (not converted to <plurals>)."
                    )

    for name, en_raw, zh_raw, note in ANDROID_PLATFORM_STRINGS:
        register_name(name, "<android-platform>")
        conv_en, _ = make_converted(en_raw)
        conv_zh, _ = make_converted(zh_raw)
        resources.append(
            Resource(
                name=name,
                kind="string",
                origin="android-platform",
                xcstrings_key=None,
                values={default_locale: conv_en, zh_locale: conv_zh},
                notes=[note],
            )
        )
        adaptations.append(f"{name}: retained as an explicit Android platform resource; {note}")

    # Android application label required by AndroidManifest.xml (@string/app_name).
    register_name("app_name", "<android:application-label>")
    existing_en = read_existing_app_name(res_dir / "values" / "strings.xml")
    existing_zh = read_existing_app_name(res_dir / zh_res_dirname / "strings.xml")
    en_text = existing_en if existing_en is not None else app_name_en
    zh_text = existing_zh if existing_zh is not None else app_name_zh
    if en_text != app_name_en or zh_text != app_name_zh:
        adaptations.append(
            "app_name: preserved customized existing app_name value(s) from destination strings.xml without duplicating."
        )
    conv_en, _ = make_converted(en_text)
    conv_zh, _ = make_converted(zh_text)
    resources.append(
        Resource(
            name="app_name",
            kind="string",
            origin="android-app-identity",
            xcstrings_key=None,
            values={default_locale: conv_en, zh_locale: conv_zh},
            notes=[
                "Added for AndroidManifest android:label=\"@string/app_name\"; "
                "mirrors xcstrings key 'app.brand' (preserved separately as app_brand)."
            ],
        )
    )

    resources.sort(key=lambda r: r.name)
    return resources, adaptations, anomalies


def render_strings_xml(resources: list[Resource], locale: str) -> str:
    lines = ['<?xml version="1.0" encoding="utf-8"?>', "<resources>"]
    for res in resources:
        val = res.values[locale]
        if res.kind == "string":
            attr = "" if val.formatted else ' formatted="false"'
            lines.append(f'    <string name="{res.name}"{attr}>{val.xml_text}</string>')
        elif res.kind == "plurals":
            lines.append(f'    <plurals name="{res.name}">')
            for quantity in PLURAL_ORDER:
                if quantity in val:
                    lines.append(
                        f'        <item quantity="{quantity}">{val[quantity].xml_text}</item>'
                    )
            lines.append("    </plurals>")
        else:
            raise ValueError(f"Unknown resource kind {res.kind!r}")
    lines.append("</resources>")
    return "\n".join(lines) + "\n"


def validate_xml_file(
    xml_text: str,
    *,
    locale: str,
    expected: dict[str, Resource],
) -> dict[str, int]:
    """Parse generated XML and verify structure, uniqueness, counts, and formatting flags."""
    try:
        root = ET.fromstring(xml_text)
    except ET.ParseError as exc:
        raise ValueError(f"Generated XML for {locale} is not well-formed: {exc}") from exc
    if root.tag != "resources":
        raise ValueError(f"Root element for {locale} must be <resources>, got <{root.tag}>")

    seen: set[str] = set()
    counts = {"string": 0, "plurals": 0, "pluralItems": 0, "formattedFalse": 0}
    for child in root:
        if child.tag not in ("string", "plurals"):
            raise ValueError(f"Unexpected element <{child.tag}> in {locale}")
        name = child.get("name")
        if not name or not re.fullmatch(r"[a-z][a-z0-9_]*", name):
            raise ValueError(f"Invalid Android resource name {name!r} in {locale}")
        if name in seen:
            raise ValueError(f"Duplicate resource name {name!r} in {locale}")
        seen.add(name)

        if name not in expected:
            raise ValueError(f"Unexpected resource {name!r} in {locale}")
        res = expected[name]
        if child.tag != res.kind:
            raise ValueError(f"Type mismatch for {name!r} in {locale}: {child.tag} != {res.kind}")

        if child.tag == "string":
            counts["string"] += 1
            fmt = child.get("formatted")
            if fmt not in (None, "false"):
                raise ValueError(f"Unexpected formatted={fmt!r} on {name!r}")
            text = child.text or ""
            has_raw_percent = "%" in text
            if fmt == "false":
                counts["formattedFalse"] += 1
                if res.argument_signature(locale) or not has_raw_percent:
                    raise ValueError(
                        f"formatted=\"false\" is only allowed on non-format strings containing '%': {name!r}"
                    )
            elif has_raw_percent and "%%" not in text and not res.argument_signature(locale):
                # A plain string with raw '%' must carry formatted="false".
                if res.origin == "xcstrings":
                    raise ValueError(f"Missing formatted=\"false\" on literal-percent string {name!r}")
        else:
            counts["plurals"] += 1
            quantities = [item.get("quantity") for item in child.findall("item")]
            if "other" not in quantities:
                raise ValueError(f"Plural {name!r} in {locale} is missing required 'other' quantity")
            if len(set(quantities)) != len(quantities):
                raise ValueError(f"Duplicate plural quantity in {name!r} ({locale})")
            for item in child.findall("item"):
                if item.get("quantity") not in VALID_PLURALS:
                    raise ValueError(f"Invalid plural quantity {item.get('quantity')!r} in {name!r}")
                counts["pluralItems"] += 1

    if seen != set(expected.keys()):
        missing = sorted(set(expected.keys()) - seen)
        raise ValueError(f"Missing resources in {locale}: {missing}")
    if "app_name" not in seen:
        raise ValueError(f"app_name is missing in {locale}")
    return counts


def verify_with_aapt2(aapt2: Path, res_dir: Path, manifest: Path) -> None:
    """Compile and link the app's resources with aapt2 into a temporary directory."""
    android_jar_candidates = sorted(
        Path.home().glob("Library/Android/sdk/platforms/android-*/android.jar")
    )
    if not android_jar_candidates:
        raise ValueError("No android.jar found under ~/Library/Android/sdk/platforms for aapt2 link")
    android_jar = android_jar_candidates[-1]
    with tempfile.TemporaryDirectory(prefix="localization-aapt2-") as tmp:
        tmp_path = Path(tmp)
        compiled = tmp_path / "compiled.zip"
        apk = tmp_path / "verify.apk"
        # AGP normally injects the namespace/applicationId package into the merged manifest;
        # replicate that in a temporary copy so the unmerged manifest can be linked standalone.
        manifest_text = manifest.read_text(encoding="utf-8")
        if not re.search(r"<manifest\b[^>]*\bpackage=", manifest_text):
            manifest_text = re.sub(
                r"<manifest\b",
                '<manifest package="com.yanglinkui.bochoy.grinder"',
                manifest_text,
                count=1,
            )
        tmp_manifest = tmp_path / "AndroidManifest.xml"
        tmp_manifest.write_text(manifest_text, encoding="utf-8")
        subprocess.run(
            [str(aapt2), "compile", "--dir", str(res_dir), "-o", str(compiled)],
            check=True,
            capture_output=True,
            text=True,
        )
        subprocess.run(
            [
                str(aapt2),
                "link",
                "-o",
                str(apk),
                "-I",
                str(android_jar),
                "--manifest",
                str(tmp_manifest),
                "--min-sdk-version",
                "26",
                "--target-sdk-version",
                "36",
                str(compiled),
            ],
            check=True,
            capture_output=True,
            text=True,
        )


def build_mapping_document(
    *,
    source: Path,
    source_bytes: bytes,
    catalog: dict[str, Any],
    resources: list[Resource],
    locales: tuple[str, str, str],
    adaptations: list[str],
    anomalies: list[str],
    counts_by_locale: dict[str, dict[str, int]],
) -> dict[str, Any]:
    default_locale, zh_locale, zh_dirname = locales
    xcstrings_count = len(catalog["strings"])
    string_count = sum(1 for r in resources if r.kind == "string")
    plural_count = sum(1 for r in resources if r.kind == "plurals")

    resources_doc: dict[str, Any] = {}
    key_map: dict[str, str] = {}
    for res in resources:
        entry: dict[str, Any] = {
            "androidType": res.kind,
            "origin": res.origin,
            "xcstringsKey": res.xcstrings_key,
            "active": res.xcstrings_key is not None,
            "locales": {
                default_locale: f"{res.kind}/{res.name}",
                zh_locale: f"{res.kind}/{res.name}",
            },
            "arguments": [],
            "formatted": True,
            "pluralCategories": {},
            "notes": res.notes,
        }
        if res.kind == "string":
            val = res.values[default_locale]
            entry["arguments"] = [a.to_dict() for a in val.args]
            entry["formatted"] = val.formatted
        else:
            quantities = sorted(
                {q for loc in (default_locale, zh_locale) for q in res.values[loc].keys()},
                key=PLURAL_ORDER.index,
            )
            entry["pluralCategories"] = {
                loc: [q for q in PLURAL_ORDER if q in res.values[loc]] for loc in (default_locale, zh_locale)
            }
            first = res.values[default_locale][quantities[0]]
            entry["arguments"] = [a.to_dict() for a in first.args]
            entry["formatted"] = first.formatted
        resources_doc[res.name] = entry
        if res.xcstrings_key is not None:
            key_map[res.xcstrings_key] = res.name

    try:
        source_display = str(source.resolve().relative_to(REPO_ROOT.parent))
    except ValueError:
        source_display = source.name

    return {
        "schemaVersion": 1,
        "generator": "tools/import_localization.py",
        "source": {
            "file": source_display,
            "sha256": hashlib.sha256(source_bytes).hexdigest(),
            "sourceLanguage": catalog.get("sourceLanguage"),
            "catalogVersion": catalog.get("version"),
            "frozenIosCommit": read_baseline_commit(),
        },
        "outputs": {
            default_locale: "values/strings.xml",
            zh_locale: f"{zh_dirname}/strings.xml",
            "mapping": "docs/reference/ios/localization-map.json",
        },
        "summary": {
            "xcstringsKeys": xcstrings_count,
            "activeXcstringsKeys": sum(1 for r in resources if r.xcstrings_key is not None),
            "omittedXcstringsKeys": len(OMITTED_IOS_KEYS),
            "stringResources": string_count,
            "pluralResources": plural_count,
            "syntheticResources": 1,
            "platformResources": sum(1 for r in resources if r.origin == "android-platform"),
            "totalResourcesPerLocale": len(resources),
            "perLocale": counts_by_locale,
        },
        "namingRules": NAMING_RULES,
        "placeholderRules": PLACEHOLDER_RULES,
        "keyMap": key_map,
        "resources": resources_doc,
        "omittedXcstringsKeys": OMITTED_IOS_KEYS,
        "adaptations": adaptations,
        "anomalies": anomalies,
    }


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Convert frozen iOS Localizable.xcstrings into deterministic Android string/plural XML and a mapping JSON.",
        formatter_class=argparse.ArgumentDefaultsHelpFormatter,
    )
    parser.add_argument("--source", type=Path, default=DEFAULT_SOURCE, help="Input .xcstrings file")
    parser.add_argument("--res-dir", type=Path, default=DEFAULT_RES_DIR, help="Android res/ directory")
    parser.add_argument("--map-out", type=Path, default=DEFAULT_MAP_OUT, help="Output mapping JSON path")
    parser.add_argument("--default-locale", default="en", help="xcstrings source/default locale")
    parser.add_argument("--zh-locale", default="zh-Hans", help="xcstrings Simplified Chinese locale")
    parser.add_argument("--zh-res-dirname", default="values-zh-rCN", help="Android resource folder for zh-Hans")
    parser.add_argument("--app-name-en", default="Bochoy Grinder", help="Default English app_name")
    parser.add_argument("--app-name-zh", default="菠菜研磨", help="Default Simplified Chinese app_name")
    parser.add_argument(
        "--check",
        action="store_true",
        help="Validate in-memory output and verify existing files match byte-for-byte without writing",
    )
    parser.add_argument(
        "--aapt2",
        type=Path,
        default=None,
        help="Optional path to aapt2 to compile/link the res directory as an extra check",
    )
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    source: Path = args.source
    res_dir: Path = args.res_dir
    map_out: Path = args.map_out

    if not source.is_file():
        print(f"error: source xcstrings not found: {source}", file=sys.stderr)
        return 2

    source_bytes = source.read_bytes()
    catalog = json.loads(source_bytes.decode("utf-8"))

    resources, adaptations, anomalies = build_resources(
        catalog,
        default_locale=args.default_locale,
        zh_locale=args.zh_locale,
        res_dir=res_dir,
        zh_res_dirname=args.zh_res_dirname,
        app_name_en=args.app_name_en,
        app_name_zh=args.app_name_zh,
    )

    default_xml = render_strings_xml(resources, args.default_locale)
    zh_xml = render_strings_xml(resources, args.zh_locale)
    expected = {r.name: r for r in resources}

    counts_by_locale = {
        args.default_locale: validate_xml_file(default_xml, locale=args.default_locale, expected=expected),
        args.zh_locale: validate_xml_file(zh_xml, locale=args.zh_locale, expected=expected),
    }

    # Cross-locale type and placeholder parity.
    for res in resources:
        if res.kind == "string":
            if (res.values[args.default_locale].formatted != res.values[args.zh_locale].formatted):
                raise ValueError(f"formatted flag mismatch across locales for {res.name!r}")
        if res.argument_signature(args.default_locale) != res.argument_signature(args.zh_locale):
            raise ValueError(f"Argument signature mismatch across locales for {res.name!r}")

    mapping_doc = build_mapping_document(
        source=source,
        source_bytes=source_bytes,
        catalog=catalog,
        resources=resources,
        locales=(args.default_locale, args.zh_locale, args.zh_res_dirname),
        adaptations=adaptations,
        anomalies=anomalies,
        counts_by_locale=counts_by_locale,
    )
    mapping_json = json.dumps(mapping_doc, ensure_ascii=False, indent=2) + "\n"

    outputs = {
        res_dir / "values" / "strings.xml": default_xml,
        res_dir / args.zh_res_dirname / "strings.xml": zh_xml,
        map_out: mapping_json,
    }

    if args.check:
        stale = [
            path for path, content in outputs.items()
            if not path.is_file() or path.read_text(encoding="utf-8") != content
        ]
        if stale:
            for path in stale:
                print(f"out-of-date: {path}", file=sys.stderr)
            return 1
    else:
        for path, content in outputs.items():
            path.parent.mkdir(parents=True, exist_ok=True)
            with path.open("w", encoding="utf-8", newline="\n") as fh:
                fh.write(content)

    if args.aapt2 is not None:
        aapt2 = args.aapt2.expanduser()
        if not aapt2.is_file():
            found = shutil.which(str(aapt2))
            if found is None:
                print(f"error: aapt2 not found: {args.aapt2}", file=sys.stderr)
                return 2
            aapt2 = Path(found)
        manifest = res_dir.parent / "AndroidManifest.xml"
        if manifest.is_file():
            try:
                verify_with_aapt2(aapt2, res_dir, manifest)
            except subprocess.CalledProcessError as exc:
                print(f"error: aapt2 verification failed:\n{exc.stderr}", file=sys.stderr)
                return 1

    summary = mapping_doc["summary"]
    print(
        f"Validated {summary['xcstringsKeys']} xcstrings keys "
        f"({summary['activeXcstringsKeys']} imported, {summary['omittedXcstringsKeys']} omitted) -> "
        f"{summary['stringResources']} strings + {summary['pluralResources']} plurals per locale "
        f"(including {summary['syntheticResources']} app_name + "
        f"{summary['platformResources']} platform strings)."
    )
    for path in outputs:
        print(f"  {path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
