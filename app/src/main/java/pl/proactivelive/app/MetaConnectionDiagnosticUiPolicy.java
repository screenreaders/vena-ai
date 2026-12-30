package pl.proactivelive.app;

final class MetaConnectionDiagnosticUiPolicy {
    private MetaConnectionDiagnosticUiPolicy() { }

    static boolean requiresGlassesAppUpdate(String sessionDiagnosticCode) {
        return "session_glasses_app_update_required".equals(sessionDiagnosticCode);
    }

    enum RecoveryAction {
        NONE,
        REGISTER,
        REQUEST_CAMERA_PERMISSION,
        UPDATE,
        WAIT
    }

    static RecoveryAction recoveryAction(String sessionDiagnosticCode,
                                         WearablesIntegration.RegistrationState registrationState) {
        if ("app_not_registered".equals(sessionDiagnosticCode)) {
            return registrationState == WearablesIntegration.RegistrationState.UNREGISTERED
                    ? RecoveryAction.REGISTER : RecoveryAction.WAIT;
        }
        if ("camera_permission_required".equals(sessionDiagnosticCode)) {
            return registrationState == WearablesIntegration.RegistrationState.REGISTERED
                    ? RecoveryAction.REQUEST_CAMERA_PERMISSION : RecoveryAction.WAIT;
        }
        if (!requiresGlassesAppUpdate(sessionDiagnosticCode)) {
            return RecoveryAction.NONE;
        }
        if (registrationState == WearablesIntegration.RegistrationState.UNREGISTERED) {
            return RecoveryAction.REGISTER;
        }
        if (registrationState == WearablesIntegration.RegistrationState.REGISTERED) {
            return RecoveryAction.UPDATE;
        }
        return RecoveryAction.WAIT;
    }
}
