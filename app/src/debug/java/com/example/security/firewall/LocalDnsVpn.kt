package com.example.security.firewall

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.DnsResolver
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.OsConstants
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore

/** Internal split DNS transport. Never register for boot, always-on, or release builds. */
class LocalDnsVpn : VpnService() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val manager by lazy { getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager }
  private val slots = Semaphore(16)
  private val writeLock = Any()
  private var lastAlert: Long? = null
  private var worker: Job? = null
  private var tunnel: ParcelFileDescriptor? = null
  private var networkWatch: ConnectivityManager.NetworkCallback? = null
  private var stopped = false

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (Build.VERSION.SDK_INT < 29) {
      stopSelf()
      return START_NOT_STICKY
    }
    return startVpn(intent)
  }

  @RequiresApi(29)
  private fun startVpn(intent: Intent?): Int {
    if (intent?.action == STOP) {
      finishSession("DNS-Filter aus")
      return START_NOT_STICKY
    }
    if (worker != null || stopped) return START_NOT_STICKY
    val level = RethinkProfile.entries.find { it.name == intent?.getStringExtra(LEVEL) }
    if (intent?.action != START || level == null || !FirewallSession.consumeStart(level)) {
      finishSession("Kein bestätigter Start")
      return START_NOT_STICKY
    }
    try {
      check(VpnService.prepare(this) == null)
      if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_NETWORK_STATE) != PackageManager.PERMISSION_GRANTED) {
        finishSession("Netzwerkstatus nicht verfügbar")
        return START_NOT_STICKY
      }
      val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
      val net = requireNotNull(cm.activeNetwork)
      check(cm.getNetworkCapabilities(net)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) == true)
      val watch = object : ConnectivityManager.NetworkCallback() {
        override fun onLost(network: Network) {
          if (network == net) mainExecutor.execute { finishSession("Netz getrennt · Filter aus") }
        }
      }
      cm.registerNetworkCallback(android.net.NetworkRequest.Builder()
        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build(), watch)
      networkWatch = watch
      manager.createNotificationChannel(NotificationChannel(
        STATE_CHANNEL, "Firewall-Status", NotificationManager.IMPORTANCE_LOW))
      manager.createNotificationChannel(NotificationChannel(
        ALERT_CHANNEL, "Firewall-Warnungen", NotificationManager.IMPORTANCE_HIGH))
      startForeground(STATUS_ID, notification("Filter wird vorbereitet"))
      FirewallSession.status.value = "Prüfe Listen …"
      worker = scope.launch {
        try {
          val rules = FirewallSession.rules(this@LocalDnsVpn, level)
          val fd = withContext(Dispatchers.Main.immediate) {
            check(ContextCompat.checkSelfPermission(this@LocalDnsVpn, Manifest.permission.ACCESS_NETWORK_STATE) == PackageManager.PERMISSION_GRANTED)
            check(!stopped && cm.activeNetwork == net && VpnService.prepare(this@LocalDnsVpn) == null)
            val device = requireNotNull(Builder().setSession("Firewall · " + level.title)
              .setBlocking(true).setMetered(false).setMtu(DnsFrame.MTU)
              .addAddress(DnsFrame.LOCAL, 32).addRoute(DnsFrame.RESOLVER, 32)
              .addDnsServer(DnsFrame.RESOLVER).allowFamily(OsConstants.AF_INET6)
              .setUnderlyingNetworks(arrayOf(net)).establish())
            tunnel = device
            FirewallSession.active.value = level
            FirewallSession.status.value = "Lokales DNS-VPN eingerichtet"
            startForeground(STATUS_ID, notification("DNS-Filter · " + level.title))
            device
          }
          pump(fd, net, rules)
          mainExecutor.execute { finishSession("DNS-Schnittstelle geschlossen") }
        } catch (_: CancellationException) {
          // Explicit stop or revoke already removed the interface.
        } catch (_: Exception) {
          mainExecutor.execute { finishSession("Filter beendet · Listen, Netzwerk oder VPN prüfen") }
        }
      }
    } catch (_: Exception) {
      finishSession("Start abgelehnt · VPN-Bestätigung und Netzwerk prüfen")
    }
    return START_NOT_STICKY
  }

  @RequiresApi(29)
  private suspend fun pump(fd: ParcelFileDescriptor, net: Network, rules: DomainRules) = coroutineScope {
    val input = FileInputStream(fd.fileDescriptor)
    val output = FileOutputStream(fd.fileDescriptor)
    val buf = ByteArray(DnsFrame.MTU)
    while (isActive) {
      val n = input.read(buf)
      if (n < 0) break
      val frame = DnsFrame.parse(buf, n) ?: continue
      val hit = rules.match(frame.host)
      if (hit != null) {
        synchronized(writeLock) { output.write(frame.blocked()) }
        FirewallSession.journal.event(System.currentTimeMillis(), TrafficJournal.Event.valueOf(hit.name.uppercase()))
        if (hit == DomainRules.Category.Malware || hit == DomainRules.Category.Scam) warn()
      } else if (slots.tryAcquire()) {
        launch {
          try {
            val answer = try {
              withTimeoutOrNull(4500L) { resolve(net, frame.question()) }
            } catch (_: IllegalArgumentException) {
              // Unsupported question on this OS: fail this lookup, not the entire filter.
              null
            }
            ensureActive()
            val reply = frame.answer(answer)
            synchronized(writeLock) { output.write(reply) }
            val error = (reply[31].toInt() and 15) == 2
            FirewallSession.journal.event(System.currentTimeMillis(),
              if (error) TrafficJournal.Event.ERROR else TrafficJournal.Event.ALLOWED)
          } finally { slots.release() }
        }
      } else {
        synchronized(writeLock) { output.write(frame.failed()) }
        FirewallSession.journal.event(System.currentTimeMillis(), TrafficJournal.Event.ERROR)
      }
    }
  }

  @RequiresApi(29)
  private suspend fun resolve(network: Network, request: ByteArray): ByteArray? =
    suspendCancellableCoroutine { continuation ->
      val signal = CancellationSignal()
      continuation.invokeOnCancellation { signal.cancel() }
      DnsResolver.getInstance().rawQuery(network, request, DnsResolver.FLAG_EMPTY,
        Executor { it.run() }, signal, object : DnsResolver.Callback<ByteArray> {
          override fun onAnswer(answer: ByteArray, rcode: Int) { continuation.resume(answer) }
          override fun onError(error: DnsResolver.DnsException) { continuation.resume(null) }
        })
    }

  private fun notification(message: String): Notification {
    val stop = PendingIntent.getService(this, 1, Intent(this, LocalDnsVpn::class.java).setAction(STOP),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    return NotificationCompat.Builder(this, STATE_CHANNEL)
      .setSmallIcon(R.drawable.ic_firewall_notice).setContentTitle("Firewall")
      .setContentText(message).setOngoing(true).setContentIntent(open)
      .addAction(R.drawable.ic_firewall_notice, "Stoppen", stop).build()
  }

  private fun warn() {
    if (!FirewallSession.alerts.value) return
    if (Build.VERSION.SDK_INT >= 33 &&
      ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
    val now = SystemClock.elapsedRealtime()
    if (lastAlert?.let { now - it < 60000L } == true) return
    lastAlert = now
    try {
      manager.notify(ALERT_ID, NotificationCompat.Builder(this, ALERT_CHANNEL)
        .setSmallIcon(R.drawable.ic_firewall_notice).setContentTitle("DNS-Anfrage blockiert")
        .setContentText("Treffer in der Malware- oder Betrugsliste. Kein Angriffsnachweis.")
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setAutoCancel(true).build())
    } catch (_: SecurityException) { FirewallSession.alerts.value = false }
  }

  override fun onRevoke() {
    android.os.Handler(android.os.Looper.getMainLooper()).post { finishSession("VPN-Berechtigung entzogen") }
  }
  override fun onDestroy() {
    finishSession("DNS-Filter aus")
    super.onDestroy()
  }

  private fun finishSession(message: String) {
    if (stopped) return
    stopped = true
    scope.cancel()
    runCatching { tunnel?.close() }
    tunnel = null
    networkWatch?.let { watch ->
      runCatching { (getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).unregisterNetworkCallback(watch) }
    }
    networkWatch = null
    FirewallSession.active.value = null
    FirewallSession.status.value = message
    FirewallSession.alerts.value = false
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  companion object {
    const val LEVEL = "level"
    const val START = "com.example.firewall.START"
    const val STOP = "com.example.firewall.STOP"
    private const val STATUS_ID = 7110
    private const val ALERT_ID = 7111
    private const val STATE_CHANNEL = "firewall_status"
    private const val ALERT_CHANNEL = "firewall_alert"
  }
}
