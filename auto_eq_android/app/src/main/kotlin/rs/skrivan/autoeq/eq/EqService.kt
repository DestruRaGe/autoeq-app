package rs.skrivan.autoeq.eq

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.audiofx.AudioEffect
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import rs.skrivan.autoeq.AutoEqApp
import rs.skrivan.autoeq.MainActivity
import rs.skrivan.autoeq.R
import rs.skrivan.autoeq.audio.Routes
import rs.skrivan.autoeq.data.ActiveEq
import rs.skrivan.autoeq.data.activeEqFor
import rs.skrivan.autoeq.dsp.Correction
import rs.skrivan.autoeq.util.Fmt
import rs.skrivan.autoeq.util.outputLabel

/**
 * Drži [DynamicsEq] aktivnim dok je ekvilajzer uključen: foreground servis sa obaveštenjem
 * (dugme „Isključi"), prati promenu izlaza i pauzira korekciju kad zvuk ne ide na izmereni zvučnik.
 */
class EqService : Service() {

    companion object {
        const val ACTION_APPLY = "rs.skrivan.autoeq.APPLY"
        const val ACTION_STOP = "rs.skrivan.autoeq.STOP"
        private const val CHANNEL = "eq"
        private const val NOTIF_ID = 7
        private const val POLL_MS = 2500L
    }

    /** globalni efekat (sesija 0) — samo kad nijedna aplikacija nije prijavila svoju sesiju */
    private val global = DynamicsEq()
    /** efekti po audio sesiji aplikacija (Spotify, YouTube Music…) — rade i preko Android Auto */
    private val sessions = java.util.concurrent.ConcurrentHashMap<Int, DynamicsEq>()
    /** šta je primenjeno na koji efekat (da se ne šalje ista konfiguracija ponovo) */
    private val appliedTo = java.util.concurrent.ConcurrentHashMap<Int, ActiveEq>()

    /** neuspeli pokušaji po sesiji — aplikacija ponekad javi sesiju malo pre nego što zaista počne da svira */
    private val failures = java.util.concurrent.ConcurrentHashMap<Int, Int>()

    /** Svi efekti (za pauzu); globalni radi samo dok nijedna sesija nije „živa", da ne bude duplo. */
    private fun effects(): List<DynamicsEq> = sessions.values.toList() + global

    private val sessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val sid = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioManager.ERROR)
            if (sid <= 0) return
            when (intent.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> openSession(sid)
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> closeSession(sid)
            }
        }
    }

    /** Nova sesija (aplikacija je počela da svira) — prvi put se globalni efekat gasi, da ne bude duplo. */
    fun openSession(sid: Int) = handler.post {
        if (sessions.containsKey(sid)) return@post
        failures.remove(sid)
        sessions[sid] = DynamicsEq(sid)
        evaluate()
    }

    fun closeSession(sid: Int) = handler.post {
        sessions.remove(sid)?.release()
        appliedTo.remove(sid)
        failures.remove(sid)
        evaluate()
    }

    /**
     * Sopstveno merenje aplikacije (provera sa uključenim EQ): efekat i na našu sesiju, sinhrono —
     * mora da važi pre nego što zvuk krene.
     */
    fun attachOwnSession(sid: Int, open: Boolean) {
        val latch = java.util.concurrent.CountDownLatch(1)
        handler.post {
            if (open) openSession(sid) else closeSession(sid)
            handler.post { latch.countDown() }
        }
        latch.await(1500, java.util.concurrent.TimeUnit.MILLISECONDS)
    }
    private var active: ActiveEq? = null
    /** poslednja korekcija prikazana u obaveštenju */
    private var shown: ActiveEq? = null
    @Volatile
    private var measuring = false
    /** A/B: ravna verzija iste glasnoće umesto korekcije */
    @Volatile
    private var comparing = false
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var am: AudioManager
    private val container get() = (application as AutoEqApp).container

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = scheduleEvaluate()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = scheduleEvaluate()
    }

    // izlaz se može promeniti i bez dodavanja/uklanjanja uređaja (izbor izlaza u sistemu) — povremena provera
    private val poll = object : Runnable {
        override fun run() {
            evaluate()
            handler.postDelayed(this, POLL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        am = getSystemService(AudioManager::class.java)
        container.eq.service = this
        am.registerAudioDeviceCallback(deviceCallback, handler)
        // aplikacije javljaju svoje audio sesije (isti mehanizam koristi Wavelet)
        val f = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        ContextCompat.registerReceiver(this, sessionReceiver, f, ContextCompat.RECEIVER_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        // ACTION_APPLY ili restart posle gašenja procesa (intent == null)
        val a = container.activeStore.load()
        if (a == null || !container.prefs.eqEnabled) {
            startInForeground(buildNotification(getString(R.string.notif_title_on), ""))
            shutdown()
            return START_NOT_STICKY
        }
        active = a
        startInForeground(buildNotification(getString(R.string.notif_title_on), a.label))
        evaluate()
        handler.removeCallbacks(poll)
        handler.postDelayed(poll, POLL_MS)
        return START_STICKY
    }

    private fun startInForeground(n: Notification) {
        ServiceCompat.startForeground(
            this, NOTIF_ID, n,
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
    }

    private fun scheduleEvaluate() {
        handler.postDelayed({ evaluate() }, 400) // ruta se ažurira malo posle povezivanja uređaja
    }

    private fun evaluate() {
        val a = active ?: return
        if (measuring) {
            effects().forEach { it.setBypassed(true) }
            return
        }
        val out = Routes.currentOutput(am)
        val outName = outputLabel(this, out)
        var matches = matchesOutput(a, out)
        // drugi izlaz → profil dodeljen tom izlazu, ako postoji
        if (!matches && a.onlyMatching && container.prefs.autoSwitch) {
            switchFor(out, a)?.let { next ->
                container.activeStore.save(next)
                active = next
                evaluate()
                return
            }
        }
        // A/B: ista glasnoća, bez korekcije (sve 0 dB, ulazno pojačanje = procenjena glasnoća korekcije)
        val target = if (comparing && matches) flatOf(a) else a
        var r: DynamicsEq.Outcome = DynamicsEq.Outcome.Ok
        // 1) sesije aplikacija (rade na svakom izlazu, i preko Android Auto)
        for (e in sessions.values.toList()) {
            if (appliedTo[e.session] == target) { e.setBypassed(!matches); continue }
            when (e.apply(target)) {
                DynamicsEq.Outcome.Ok -> { appliedTo[e.session] = target; failures.remove(e.session); e.setBypassed(!matches) }
                is DynamicsEq.Outcome.Failed -> {
                    // ponovi kasnije (sesija možda još nema zvuk); posle 6 pokušaja odustani od nje
                    e.release()
                    val n = (failures[e.session] ?: 0) + 1
                    if (n >= 6) { sessions.remove(e.session); failures.remove(e.session) }
                    else { failures[e.session] = n; handler.postDelayed({ evaluate() }, 700L * n) }
                }
            }
        }
        // 2) globalni efekat samo dok nijedna sesija ne radi — inače bi zvuk te aplikacije dobio EQ dvaput
        val anyLive = sessions.keys.any { appliedTo.containsKey(it) }
        if (anyLive) {
            if (appliedTo.remove(0) != null) global.release()
        } else {
            if (appliedTo[0] != target) {
                when (val o = global.apply(target)) {
                    DynamicsEq.Outcome.Ok -> appliedTo[0] = target
                    is DynamicsEq.Outcome.Failed -> r = o
                }
            }
            global.setBypassed(!matches)
        }
        val changed = target === a && target != shown
        if (changed) shown = target
        when (r) {
            DynamicsEq.Outcome.Ok -> {
                val apps = sessions.keys.count { appliedTo.containsKey(it) }
                val status = if (matches) EqStatus.Active(a.label, outName, apps) else EqStatus.Paused(a.label, outName)
                // nova korekcija menja i Preamp u obaveštenju, pa se ono osvežava i kad je status isti
                if (changed || status != container.eq.status.value) {
                    container.eq.publish(status)
                    notifyStatus(status)
                    TileService.requestListeningState(this, ComponentName(this, EqTileService::class.java))
                }
            }
            is DynamicsEq.Outcome.Failed -> {
                container.eq.publish(EqStatus.Failed(r.reason, r.detail))
                container.prefs.eqEnabled = false
                shutdown(keepStatus = true)
            }
        }
    }

    private fun releaseAll() {
        global.release()
        sessions.values.forEach { it.release() }
        sessions.clear()
        appliedTo.clear()
        failures.clear()
    }

    private fun flatOf(a: ActiveEq): ActiveEq {
        val off = Correction.loudnessOffset(a.bands.toDoubleArray(), a.gains.toDoubleArray(), a.preampDb)
        return a.copy(gains = List(a.gains.size) { 0.0 }, preampDb = off,
            gainsRight = a.gainsRight?.let { g -> List(g.size) { 0.0 } }, preampRightDb = a.gainsRight?.let { off })
    }

    fun setComparing(c: Boolean) {
        comparing = c
        handler.post { evaluate() }
    }

    private fun matchesOutput(a: ActiveEq, out: rs.skrivan.autoeq.data.OutputInfo) =
        !a.onlyMatching || a.output == null || a.output.assignKey == out.assignKey

    /** Profil dodeljen izlazu [out] kao nova aktivna korekcija (ili null ako ga nema). */
    private fun switchFor(out: rs.skrivan.autoeq.data.OutputInfo, current: ActiveEq): ActiveEq? {
        val id = container.outputProfiles.profileFor(out.assignKey) ?: return null
        if (id == current.profileId) return null
        val all = container.profiles.profiles.value
        val p = all.firstOrNull { it.id == id } ?: return null
        return runCatching { activeEqFor(p, all, onlyMatching = true) }.getOrNull()
    }

    /** Pauza mora da važi odmah, pre nego što merenje krene; nastavak ide kroz evaluate() na glavnoj niti. */
    fun setMeasuring(m: Boolean) {
        measuring = m
        if (m) effects().forEach { it.setBypassed(true) } else handler.post { evaluate() }
    }

    private fun notifyStatus(s: EqStatus) {
        val a = active ?: return
        val pre = getString(R.string.preamp_value, Fmt.db(a.preampDb))
        val n = when (s) {
            is EqStatus.Paused -> buildNotification(getString(R.string.notif_title_paused),
                getString(R.string.apply_status_paused, s.output))
            else -> buildNotification(getString(R.string.notif_title_on), "${a.label} · $pre")
        }
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, n)
    }

    private fun buildNotification(title: String, text: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW)
                    .apply { description = getString(R.string.notif_channel_desc); setShowBadge(false) }
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, EqService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_eq)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setColor(ContextCompat.getColor(this, R.color.accent))
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(R.string.notif_stop), stop)
            .build()
    }

    private fun shutdown(keepStatus: Boolean = false) {
        handler.removeCallbacksAndMessages(null)
        releaseAll()
        active = null
        shown = null
        if (!keepStatus) {
            container.prefs.eqEnabled = false
            container.eq.publish(EqStatus.Off)
        }
        TileService.requestListeningState(this, ComponentName(this, EqTileService::class.java))
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        runCatching { am.unregisterAudioDeviceCallback(deviceCallback) }
        runCatching { unregisterReceiver(sessionReceiver) }
        releaseAll()
        if (container.eq.service === this) container.eq.service = null
        if (container.eq.status.value !is EqStatus.Failed && !container.prefs.eqEnabled) container.eq.publish(EqStatus.Off)
        super.onDestroy()
    }
}

/** Posle restarta telefona (ili ažuriranja aplikacije) vraća ekvilajzer ako je bio uključen. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val c = (context.applicationContext as AutoEqApp).container
        if (c.prefs.eqEnabled && c.activeStore.load() != null) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, EqService::class.java).setAction(EqService.ACTION_APPLY))
            }
        }
    }
}

/** Pločica u brzim podešavanjima: uključi/isključi poslednju primenjenu korekciju. */
class EqTileService : TileService() {
    private val container get() = (application as AutoEqApp).container

    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    override fun onClick() {
        super.onClick()
        val c = container
        if (c.prefs.eqEnabled) {
            c.eq.turnOff()
        } else {
            val a = c.activeStore.load()
            if (a == null) {
                openApp()
                return
            }
            try {
                c.eq.turnOn(a)
            } catch (e: Exception) { // npr. zabrana pokretanja servisa iz pozadine
                c.prefs.eqEnabled = false
                openApp()
            }
        }
        refresh()
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val c = container
        val on = c.prefs.eqEnabled
        tile.state = if (c.activeStore.load() == null) Tile.STATE_UNAVAILABLE else if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_label)
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = c.activeStore.load()?.label
        tile.updateTile()
    }

    private fun openApp() {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 2, i, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(i)
        }
    }
}
