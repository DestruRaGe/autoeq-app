package rs.skrivan.autoeq.eq

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rs.skrivan.autoeq.data.ActiveEq
import rs.skrivan.autoeq.data.ActiveEqStore
import rs.skrivan.autoeq.data.Prefs

sealed interface EqStatus {
    data object Off : EqStatus
    /** [apps] = broj audio sesija aplikacija na koje je EQ zakačen (0 = globalni efekat) */
    data class Active(val label: String, val output: String, val apps: Int = 0) : EqStatus
    data class Paused(val label: String, val output: String) : EqStatus
    data class Failed(val reason: DynamicsEq.Reason, val detail: String) : EqStatus
}

/**
 * Jedino mesto preko kog aplikacija upravlja sistemskim ekvilajzerom. Sam efekat živi u [EqService]
 * (foreground servis), da bi radio i kad je aplikacija zatvorena.
 */
class EqController(
    private val context: Context,
    private val store: ActiveEqStore,
    private val prefs: Prefs,
) {
    private val _status = MutableStateFlow<EqStatus>(EqStatus.Off)
    val status: StateFlow<EqStatus> = _status.asStateFlow()

    /** Servis koji trenutno radi (isti proces) — za sinhronu pauzu tokom merenja. */
    @Volatile
    internal var service: EqService? = null

    val enabled: Boolean get() = prefs.eqEnabled

    fun active(): ActiveEq? = store.load()

    fun turnOn(eq: ActiveEq) {
        store.save(eq)
        prefs.eqEnabled = true
        send(EqService.ACTION_APPLY)
    }

    /** Nova korekcija za ekvilajzer koji već radi (npr. promena podešavanja dok se sluša). */
    fun update(eq: ActiveEq) {
        store.save(eq)
        if (prefs.eqEnabled) send(EqService.ACTION_APPLY)
    }

    fun turnOff() {
        _comparing.value = false
        prefs.eqEnabled = false
        if (service != null) send(EqService.ACTION_STOP) else publish(EqStatus.Off)
    }

    fun setOnlyMatching(only: Boolean) {
        val a = store.load() ?: return
        update(a.copy(onlyMatching = only))
    }

    private val _comparing = MutableStateFlow(false)
    /** A/B: true = sluša se bez korekcije (ravno), ali iste glasnoće */
    val comparing: StateFlow<Boolean> = _comparing.asStateFlow()

    fun setComparing(flat: Boolean) {
        if (_comparing.value == flat) return
        _comparing.value = flat
        service?.setComparing(flat)
    }

    /** Sesija našeg merenja (sinhrono, sa niti merenja). */
    fun ownSession(sid: Int, open: Boolean) {
        service?.attachOwnSession(sid, open)
    }

    /** Merenje mora da „čuje" zvučnik bez korekcije — inače bi se korigovalo dvaput. */
    fun pauseForMeasurement(paused: Boolean) {
        service?.setMeasuring(paused)
    }

    /** Poziva se pri pokretanju aplikacije: ako je EQ bio uključen, servis mora da radi. */
    fun restoreIfNeeded() {
        if (prefs.eqEnabled && store.load() != null && service == null) send(EqService.ACTION_APPLY)
    }

    internal fun publish(s: EqStatus) {
        _status.value = s
    }

    private fun send(action: String) {
        val i = Intent(context, EqService::class.java).setAction(action)
        if (action == EqService.ACTION_STOP) context.startService(i)
        else ContextCompat.startForegroundService(context, i)
    }
}
