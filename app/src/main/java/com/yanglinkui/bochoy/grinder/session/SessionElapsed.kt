package com.yanglinkui.bochoy.grinder.session

import java.time.Instant

/** Whole seconds elapsed from the real device grinding start; never a local countdown. */
object SessionElapsed {
    fun seconds(startedAt: Instant, at: Instant): Long =
        java.time.Duration.between(startedAt, at).seconds.coerceAtLeast(0L)
}
