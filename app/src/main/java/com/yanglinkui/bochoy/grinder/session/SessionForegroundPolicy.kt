package com.yanglinkui.bochoy.grinder.session

/** Pure policy deciding when Android needs a connected-device foreground service. */
object SessionForegroundPolicy {
    fun requiresForeground(state: GrindSessionCoordinator.State): Boolean {
        if (state.isReadOnlyRecoveryActive) return true
        when (state.phase) {
            GrindSessionCoordinator.Phase.Sending,
            GrindSessionCoordinator.Phase.Starting,
            is GrindSessionCoordinator.Phase.Grinding,
            -> return true
            else -> Unit
        }
        val run = state.multiStepRun ?: return false
        return run.hasStarted && run.transition is MultiStepRunState.Transition.Waiting
    }
}
