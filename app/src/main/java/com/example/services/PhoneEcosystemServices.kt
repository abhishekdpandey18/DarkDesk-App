package com.example.services

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.CancellationSignal
import android.provider.DocumentsContract
import android.provider.Telephony
import android.telecom.TelecomManager
import android.telephony.PhoneStateListener
import android.telephony.SmsManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.ActiveCallAlert
import com.example.data.PhoneBatterySnapshot
import com.example.data.SmsMessageItem
import com.example.data.SmsThreadItem
import com.example.network.DarkDeskProtocol
import com.example.network.TlsManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Alarm-stream ringtone player for Find My Phone (`0x16`) and Ping (`0x17`).
 */
class FindPhonePlayer(private val context: Context) {
    private var ringtone: Ringtone? = null

    fun startRinging(customToneUri: String = "") {
        stop()
        runCatching {
            val uri = customToneUri.takeIf { it.isNotBlank() }?.let(Uri::parse)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val rt = RingtoneManager.getRingtone(context, uri)
            rt?.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                rt?.isLooping = true
            }
            rt?.play()
            ringtone = rt
        }.onFailure { Log.w("FindPhonePlayer", "Ring failed: ${it.message}") }
    }

    fun playPingChime(customToneUri: String = "") {
        runCatching {
            val uri = customToneUri.takeIf { it.isNotBlank() }?.let(Uri::parse)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            RingtoneManager.getRingtone(context, uri)?.play()
        }
    }

    fun stop() {
        runCatching { ringtone?.stop() }
        ringtone = null
    }
}

/**
 * BroadcastReceiver emitting live phone battery percentage & charging status.
 */
class PhoneBatteryMonitor(private val context: Context) {
    private val _battery = MutableStateFlow(PhoneBatterySnapshot())
    val battery: StateFlow<PhoneBatterySnapshot> = _battery.asStateFlow()

    private val registered = AtomicBoolean(false)
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            _battery.value = PhoneBatterySnapshot(
                percent = ((level * 100f) / scale).toInt().coerceIn(0, 100),
                charging = charging
            )
        }
    }

    fun start() {
        if (!registered.compareAndSet(false, true)) return
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val sticky = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        receiver.onReceive(context, sticky)
    }

    fun stop() {
        if (!registered.compareAndSet(true, false)) return
        runCatching { context.unregisterReceiver(receiver) }
    }
}

/**
 * Monitors incoming/active phone calls and handles remote silence ringer (`0x1C`).
 */
class CallMonitor(private val context: Context) {
    private var telephonyCallback: Any? = null
    @Suppress("DEPRECATION")
    private var legacyListener: PhoneStateListener? = null
    private var onCallState: ((ActiveCallAlert) -> Unit)? = null

    fun start(listener: (ActiveCallAlert) -> Unit) {
        onCallState = listener
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val tm = context.getSystemService(TelephonyManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(state: Int) {
                    emitState(state, "")
                }
            }
            runCatching {
                tm.registerTelephonyCallback(context.mainExecutor, cb)
                telephonyCallback = cb
            }
        } else {
            @Suppress("DEPRECATION")
            val pl = object : PhoneStateListener() {
                @Deprecated("Deprecated in Java")
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    emitState(state, phoneNumber.orEmpty())
                }
            }
            @Suppress("DEPRECATION")
            runCatching {
                tm.listen(pl, PhoneStateListener.LISTEN_CALL_STATE)
                legacyListener = pl
            }
        }
    }

    private fun emitState(state: Int, number: String) {
        val label = when (state) {
            TelephonyManager.CALL_STATE_RINGING -> "ringing"
            TelephonyManager.CALL_STATE_OFFHOOK -> "active"
            else -> "idle"
        }
        onCallState?.invoke(ActiveCallAlert(state = label, number = number))
    }

    @SuppressLint("MissingPermission")
    fun silenceRinger(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val hasAnswer = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ANSWER_PHONE_CALLS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasAnswer) return false
        return runCatching {
            val telecom = context.getSystemService(TelecomManager::class.java)
            @Suppress("DEPRECATION")
            telecom?.silenceRinger()
            true
        }.getOrDefault(false)
    }

    fun stop() {
        val tm = context.getSystemService(TelephonyManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val cb = telephonyCallback as? TelephonyCallback
            if (cb != null) runCatching { tm.unregisterTelephonyCallback(cb) }
            telephonyCallback = null
        } else {
            @Suppress("DEPRECATION")
            legacyListener?.let { pl -> runCatching { tm.listen(pl, PhoneStateListener.LISTEN_NONE) } }
            legacyListener = null
        }
        onCallState = null
    }
}

/**
 * Play-safe ContentResolver SMS reader & sender (Protocol v1.6 packets 0x1A–0x1B).
 * Only executes when runtime SMS permissions are explicitly granted.
 */
object SmsHelper {
    fun hasReadPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    fun hasSendPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    fun loadThreads(context: Context, query: String = "", limit: Int = 30): List<SmsThreadItem> {
        if (!hasReadPermission(context)) return emptyList()
        val seen = linkedMapOf<String, SmsThreadItem>()
        val projection = arrayOf(
            Telephony.Sms.THREAD_ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.READ
        )
        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val threadIdx = cursor.getColumnIndex(Telephony.Sms.THREAD_ID)
                val addrIdx = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndex(Telephony.Sms.BODY)
                val dateIdx = cursor.getColumnIndex(Telephony.Sms.DATE)
                val readIdx = cursor.getColumnIndex(Telephony.Sms.READ)
                while (cursor.moveToNext() && seen.size < limit) {
                    val threadId = cursor.getString(threadIdx).orEmpty()
                    if (threadId.isBlank() || seen.containsKey(threadId)) continue
                    val address = cursor.getString(addrIdx).orEmpty().ifBlank { "Unknown" }
                    val body = cursor.getString(bodyIdx).orEmpty()
                    val date = cursor.getLong(dateIdx)
                    val unread = if (cursor.getInt(readIdx) == 0) 1 else 0
                    if (query.isNotBlank() &&
                        !address.contains(query, ignoreCase = true) &&
                        !body.contains(query, ignoreCase = true)
                    ) {
                        continue
                    }
                    seen[threadId] = SmsThreadItem(
                        threadId = threadId,
                        address = address,
                        displayName = address,
                        snippet = body.take(120),
                        timestampMs = date,
                        unreadCount = unread
                    )
                }
            }
        }
        return seen.values.toList()
    }

    fun loadMessages(context: Context, threadId: String, limit: Int = 50): List<SmsMessageItem> {
        if (!hasReadPermission(context) || threadId.isBlank()) return emptyList()
        val items = mutableListOf<SmsMessageItem>()
        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.THREAD_ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.TYPE
        )
        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                "${Telephony.Sms.THREAD_ID} = ?",
                arrayOf(threadId),
                "${Telephony.Sms.DATE} ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(Telephony.Sms._ID)
                val addrIdx = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndex(Telephony.Sms.BODY)
                val dateIdx = cursor.getColumnIndex(Telephony.Sms.DATE)
                val typeIdx = cursor.getColumnIndex(Telephony.Sms.TYPE)
                while (cursor.moveToNext()) {
                    items += SmsMessageItem(
                        id = cursor.getString(idIdx).orEmpty(),
                        threadId = threadId,
                        address = cursor.getString(addrIdx).orEmpty(),
                        body = cursor.getString(bodyIdx).orEmpty(),
                        timestampMs = cursor.getLong(dateIdx),
                        isIncoming = cursor.getInt(typeIdx) == Telephony.Sms.MESSAGE_TYPE_INBOX
                    )
                }
            }
        }
        return items.takeLast(limit)
    }

    fun sendSms(context: Context, address: String, body: String): Boolean {
        if (!hasSendPermission(context) || address.isBlank() || body.isBlank()) return false
        return runCatching {
            val manager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            val parts = manager.divideMessage(body)
            if (parts.size > 1) {
                manager.sendMultipartTextMessage(address, null, parts, null, null)
            } else {
                manager.sendTextMessage(address, null, body, null, null)
            }
            true
        }.getOrDefault(false)
    }
}

/**
 * Play-safe SAF file bridge server (`0x18`, port 5904).
 * Scoped strictly to the user-chosen OpenDocumentTree URI with ephemeral token auth.
 * Line-based protocol over TLS: `TOKEN <tok>\nLIST\n` or `GET <filename>\n`.
 */
class SafFileBridgeServer(private val context: Context) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()

    @Volatile
    var ephemeralToken: String = ""
        private set

    @Volatile
    var activeTreeUri: Uri? = null
        private set

    @Volatile
    var isTls: Boolean = false
        private set

    fun start(treeUriString: String, port: Int = DarkDeskProtocol.DEFAULT_SFTP_PORT): String? {
        if (treeUriString.isBlank()) return null
        val uri = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return null
        stop()
        activeTreeUri = uri
        val tokenBytes = ByteArray(18)
        SecureRandom().nextBytes(tokenBytes)
        val token = tokenBytes.joinToString("") { String.format("%02x", it) }
        ephemeralToken = token
        val ss = TlsManager.createServerSocket(port)?.also { isTls = true }
            ?: runCatching { ServerSocket(port) }.getOrNull()?.also { isTls = false }
            ?: return null
        serverSocket = ss
        running.set(true)
        executor.execute {
            while (running.get()) {
                val client = runCatching { ss.accept() }.getOrNull() ?: break
                executor.execute { handleClient(client, uri, token) }
            }
        }
        return token
    }

    private fun handleClient(socket: Socket, treeUri: Uri, expectedToken: String) {
        socket.use { s ->
            s.soTimeout = 10_000
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8))
            val out = s.getOutputStream()
            val authLine = reader.readLine()?.trim().orEmpty()
            val provided = authLine.removePrefix("TOKEN ").trim()
            val ok = MessageDigest.isEqual(
                provided.toByteArray(StandardCharsets.UTF_8),
                expectedToken.toByteArray(StandardCharsets.UTF_8)
            )
            if (!ok) {
                out.write("ERR UNAUTHORIZED\n".toByteArray(StandardCharsets.UTF_8))
                out.flush()
                return
            }
            val cmdLine = reader.readLine()?.trim().orEmpty()
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocId)
            when {
                cmdLine == "LIST" -> {
                    val names = mutableListOf<String>()
                    runCatching {
                        context.contentResolver.query(
                            childrenUri,
                            arrayOf(
                                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                                DocumentsContract.Document.COLUMN_MIME_TYPE,
                                DocumentsContract.Document.COLUMN_SIZE
                            ),
                            null,
                            null,
                            null
                        )?.use { c ->
                            while (c.moveToNext()) {
                                val name = c.getString(0).orEmpty()
                                val mime = c.getString(1).orEmpty()
                                val size = c.getLong(2)
                                if (mime != DocumentsContract.Document.MIME_TYPE_DIR && name.isNotBlank()) {
                                    names += "${DarkDeskProtocol.sanitizeFilename(name)}\t$size"
                                }
                            }
                        }
                    }
                    out.write(("OK ${names.size}\n" + names.joinToString("\n") + "\n").toByteArray(StandardCharsets.UTF_8))
                    out.flush()
                }
                cmdLine.startsWith("GET ") -> {
                    val requested = DarkDeskProtocol.sanitizeFilename(cmdLine.removePrefix("GET ").trim())
                    var matchedDocId: String? = null
                    runCatching {
                        context.contentResolver.query(
                            childrenUri,
                            arrayOf(
                                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                                DocumentsContract.Document.COLUMN_DISPLAY_NAME
                            ),
                            null,
                            null,
                            null
                        )?.use { c ->
                            while (c.moveToNext()) {
                                val name = DarkDeskProtocol.sanitizeFilename(c.getString(1).orEmpty())
                                if (name == requested) {
                                    matchedDocId = c.getString(0)
                                    break
                                }
                            }
                        }
                    }
                    if (matchedDocId == null) {
                        out.write("ERR NOT_FOUND\n".toByteArray(StandardCharsets.UTF_8))
                        out.flush()
                        return
                    }
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, matchedDocId!!)
                    runCatching {
                        context.contentResolver.openInputStream(docUri)?.use { input ->
                            out.write("OK\n".toByteArray(StandardCharsets.UTF_8))
                            input.copyTo(out)
                            out.flush()
                        } ?: run {
                            out.write("ERR OPEN_FAILED\n".toByteArray(StandardCharsets.UTF_8))
                            out.flush()
                        }
                    }
                }
                else -> {
                    out.write("ERR UNKNOWN\n".toByteArray(StandardCharsets.UTF_8))
                    out.flush()
                }
            }
        }
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        ephemeralToken = ""
    }
}

/**
 * Native framework BiometricPrompt helper (no extra androidx.biometric dependency).
 * Gates Desktop Unlock (`0x1D`) behind biometric or device credential authentication.
 */
object BiometricAuthHelper {
    fun isAvailable(context: Context): Boolean {
        val km = context.getSystemService(KeyguardManager::class.java)
        if (km?.isDeviceSecure == true) return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val bm = context.getSystemService(BiometricManager::class.java)
            bm?.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            ) == BiometricManager.BIOMETRIC_SUCCESS
        } else {
            false
        }
    }

    fun authenticate(
        activity: Activity,
        title: String = "Unlock Desktop",
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val builder = BiometricPrompt.Builder(activity)
                .setTitle(title)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            } else {
                @Suppress("DEPRECATION")
                builder.setDeviceCredentialAllowed(true)
            }
            val signal = CancellationSignal()
            builder.build().authenticate(
                signal,
                activity.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        onError(errString?.toString().orEmpty().ifBlank { "Auth cancelled" })
                    }
                }
            )
        } else {
            val km = activity.getSystemService(KeyguardManager::class.java)
            if (km?.isDeviceSecure == true) {
                onError("Device unlock requires API 28+")
            } else {
                onError("Set device lock first")
            }
        }
    }
}
