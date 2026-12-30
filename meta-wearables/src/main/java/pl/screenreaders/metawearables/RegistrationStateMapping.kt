package pl.screenreaders.metawearables

import com.meta.wearable.dat.core.types.RegistrationState as DatRegistrationState

internal fun mapRegistrationState(state: DatRegistrationState): MetaWearablesController.RegistrationState =
    when (state) {
        DatRegistrationState.UNAVAILABLE, DatRegistrationState.AVAILABLE ->
            MetaWearablesController.RegistrationState.UNREGISTERED
        DatRegistrationState.REGISTERING -> MetaWearablesController.RegistrationState.REGISTERING
        DatRegistrationState.REGISTERED -> MetaWearablesController.RegistrationState.REGISTERED
        DatRegistrationState.UNREGISTERING -> MetaWearablesController.RegistrationState.UNREGISTERING
    }

internal fun shouldStartRegistration(state: DatRegistrationState): Boolean =
    state == DatRegistrationState.UNAVAILABLE || state == DatRegistrationState.AVAILABLE
