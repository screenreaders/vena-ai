package pl.proactivelive.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class MetaConnectionDiagnosticUiPolicyTest {
    @Test
    public void recognizesNormalizedGlassesUpdateRequiredCode() {
        assertTrue(MetaConnectionDiagnosticUiPolicy.requiresGlassesAppUpdate(
                "session_glasses_app_update_required"));
    }

    @Test
    public void selectsRegistrationBeforeUpdateWhenDatAppIsNotRegistered() {
        assertEquals(MetaConnectionDiagnosticUiPolicy.RecoveryAction.REGISTER,
                MetaConnectionDiagnosticUiPolicy.recoveryAction(
                        "session_glasses_app_update_required", WearablesIntegration.RegistrationState.UNREGISTERED));
        assertEquals(MetaConnectionDiagnosticUiPolicy.RecoveryAction.UPDATE,
                MetaConnectionDiagnosticUiPolicy.recoveryAction(
                        "session_glasses_app_update_required", WearablesIntegration.RegistrationState.REGISTERED));
    }

    @Test
    public void onlyStartsRegistrationWhenCurrentStateIsUnregistered() {
        assertEquals(MetaConnectionDiagnosticUiPolicy.RecoveryAction.REGISTER,
                MetaConnectionDiagnosticUiPolicy.recoveryAction(
                        "app_not_registered", WearablesIntegration.RegistrationState.UNREGISTERED));
        assertEquals(MetaConnectionDiagnosticUiPolicy.RecoveryAction.WAIT,
                MetaConnectionDiagnosticUiPolicy.recoveryAction(
                        "app_not_registered", WearablesIntegration.RegistrationState.REGISTERED));
        assertEquals(MetaConnectionDiagnosticUiPolicy.RecoveryAction.WAIT,
                MetaConnectionDiagnosticUiPolicy.recoveryAction(
                        "app_not_registered", WearablesIntegration.RegistrationState.UNKNOWN));
    }

    @Test
    public void selectsCameraPermissionOnlyWhenRegistered() {
        assertEquals(MetaConnectionDiagnosticUiPolicy.RecoveryAction.REQUEST_CAMERA_PERMISSION,
                MetaConnectionDiagnosticUiPolicy.recoveryAction(
                        "camera_permission_required", WearablesIntegration.RegistrationState.REGISTERED));
        assertEquals(MetaConnectionDiagnosticUiPolicy.RecoveryAction.WAIT,
                MetaConnectionDiagnosticUiPolicy.recoveryAction(
                        "camera_permission_required", WearablesIntegration.RegistrationState.UNKNOWN));
        assertEquals(MetaConnectionDiagnosticUiPolicy.RecoveryAction.WAIT,
                MetaConnectionDiagnosticUiPolicy.recoveryAction(
                        "camera_permission_required", WearablesIntegration.RegistrationState.REGISTERING));
        assertEquals(MetaConnectionDiagnosticUiPolicy.RecoveryAction.WAIT,
                MetaConnectionDiagnosticUiPolicy.recoveryAction(
                        "camera_permission_required", WearablesIntegration.RegistrationState.UNREGISTERED));
    }

    @Test
    public void waitsForRegistrationStateAndHidesRecoveryForOtherErrors() {
        assertEquals(MetaConnectionDiagnosticUiPolicy.RecoveryAction.WAIT,
                MetaConnectionDiagnosticUiPolicy.recoveryAction(
                        "session_glasses_app_update_required", WearablesIntegration.RegistrationState.UNKNOWN));
        assertEquals(MetaConnectionDiagnosticUiPolicy.RecoveryAction.WAIT,
                MetaConnectionDiagnosticUiPolicy.recoveryAction(
                        "session_glasses_app_update_required", WearablesIntegration.RegistrationState.REGISTERING));
        assertEquals(MetaConnectionDiagnosticUiPolicy.RecoveryAction.WAIT,
                MetaConnectionDiagnosticUiPolicy.recoveryAction(
                        "session_glasses_app_update_required", WearablesIntegration.RegistrationState.UNREGISTERING));
        assertEquals(MetaConnectionDiagnosticUiPolicy.RecoveryAction.NONE,
                MetaConnectionDiagnosticUiPolicy.recoveryAction(
                        "session_other", WearablesIntegration.RegistrationState.UNREGISTERED));
        assertEquals(MetaConnectionDiagnosticUiPolicy.RecoveryAction.NONE,
                MetaConnectionDiagnosticUiPolicy.recoveryAction(null, WearablesIntegration.RegistrationState.REGISTERED));
    }

}
