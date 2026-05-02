package com.shelterpro.adb

import android.content.Context
import android.util.Base64
import android.util.Log
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.math.BigInteger
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.CRC32

/**
 * Minimal ADB wire-protocol client.
 *
 * Connects to the device's own adbd on localhost:5555 (after `adb tcpip 5555`).
 * Keeps a single authenticated connection alive — no re-auth per command.
 *
 * First connection: device shows "Allow USB debugging? — Always allow" dialog.
 * After approval the key is stored in /data/misc/adb/adb_keys and all future
 * connections authenticate silently via RSA signature (no dialog).
 */
class AdbClient(private val context: Context) {

    companion object {
        private const val TAG = "AdbClient"
        const val PORT = 5555
        private const val HOST = "127.0.0.1"
        private const val CONNECT_TIMEOUT = 5_000
        private const val READ_TIMEOUT = 30_000   // covers "Allow debugging?" dialog wait

        private const val CMD_CNXN = 0x4e584e43
        private const val CMD_AUTH = 0x48545541
        private const val CMD_OPEN = 0x4e45504f
        private const val CMD_OKAY = 0x59414b4f
        private const val CMD_CLSE = 0x45534c43
        private const val CMD_WRTE = 0x45545257

        private const val AUTH_TOKEN      = 1
        private const val AUTH_SIGNATURE  = 2
        private const val AUTH_RSAPUBLICKEY = 3

        private const val ADB_VERSION = 0x01000000
        private const val MAX_DATA    = 256 * 1024
        private const val NUM_WORDS   = 64   // 2048-bit key = 64 × 32-bit words
    }

    private var privateKey: PrivateKey? = null
    private var adbPublicKeyBytes: ByteArray? = null

    // Persistent authenticated connection — reused across runShell() calls
    private var sock: Socket? = null
    private var output: DataOutputStream? = null
    private var input:  DataInputStream?  = null
    private val streamId = AtomicInteger(1)

    // Cache the port probe for 1 second so bulk ops don't burn multiple 500ms timeouts per run
    @Volatile private var portCacheValue: Boolean = false
    @Volatile private var portCacheExpiresAt: Long = 0L

    val isPortOpen: Boolean
        get() {
            val now = System.currentTimeMillis()
            if (now < portCacheExpiresAt) return portCacheValue
            val open = runCatching {
                Socket().use { it.connect(java.net.InetSocketAddress(HOST, PORT), 500) }
                true
            }.getOrElse { false }
            portCacheValue = open
            portCacheExpiresAt = now + 1000
            return open
        }

    init { loadOrGenerateKeys() }

    // ── Key management ────────────────────────────────────────────────────────

    private fun loadOrGenerateKeys() {
        val privFile = File(context.filesDir, "adb.key")
        val pubFile  = File(context.filesDir, "adb.pub")
        if (privFile.exists() && pubFile.exists()) {
            runCatching {
                privateKey        = KeyFactory.getInstance("RSA")
                                        .generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                adbPublicKeyBytes = pubFile.readBytes()
                return
            }
        }
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        privateKey = pair.private
        adbPublicKeyBytes = encodeAdbPublicKey(pair.public as RSAPublicKey)
        // Persist, but don't let IO failure disable the in-memory keys — next session will regen.
        runCatching { privFile.writeBytes(pair.private.encoded) }
            .onFailure { Log.w(TAG, "Could not persist ADB private key: $it") }
        runCatching { pubFile.writeBytes(adbPublicKeyBytes!!) }
            .onFailure { Log.w(TAG, "Could not persist ADB public key: $it") }
    }

    /**
     * Encodes an RSA-2048 public key in the custom Android ADB binary format:
     *   struct { int32 len; int32 n0inv; int32 n[64]; int32 rr[64]; int32 exponent; }
     * base64-encoded, followed by " ShelterPro\0".
     */
    private fun encodeAdbPublicKey(pub: RSAPublicKey): ByteArray {
        val n    = pub.modulus
        val mask = BigInteger.valueOf(0xFFFFFFFFL)

        val nWords = IntArray(NUM_WORDS)
        var tmp = n
        for (i in 0 until NUM_WORDS) { nWords[i] = tmp.and(mask).toInt(); tmp = tmp.shiftRight(32) }

        val n0 = nWords[0].toLong() and 0xFFFFFFFFL
        var inv = n0
        // Each iteration must be masked to 32 bits to stay in modular 2^32 arithmetic
        repeat(31) { inv = (inv * (2L - n0 * inv)) and 0xFFFFFFFFL }
        val n0inv = (-inv).toInt()

        val R  = BigInteger.ONE.shiftLeft(32 * NUM_WORDS)
        val rr = R.multiply(R).mod(n)
        val rrWords = IntArray(NUM_WORDS)
        var tmp2 = rr
        for (i in 0 until NUM_WORDS) { rrWords[i] = tmp2.and(mask).toInt(); tmp2 = tmp2.shiftRight(32) }

        val buf = ByteBuffer.allocate(4 + 4 + NUM_WORDS * 4 + NUM_WORDS * 4 + 4)
            .order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(NUM_WORDS); buf.putInt(n0inv)
        nWords.forEach  { buf.putInt(it) }
        rrWords.forEach { buf.putInt(it) }
        buf.putInt(65537)

        val b64 = Base64.encodeToString(buf.array(), Base64.NO_WRAP)
        return "$b64 ShelterPro\u0000".toByteArray(Charsets.UTF_8)
    }

    // ── Shell execution ───────────────────────────────────────────────────────

    /**
     * Runs [command] as ADB shell, returns stdout.
     * Reuses the authenticated connection; reconnects transparently if it dropped.
     */
    @Synchronized
    fun runShell(command: String): String {
        ensureConnected()
        return try {
            execShell(output!!, input!!, command)
        } catch (e: Exception) {
            // Socket went stale mid-command — reconnect once and retry
            Log.w(TAG, "Shell failed, reconnecting: $e")
            dropConnection()
            connect()
            execShell(output!!, input!!, command)
        }
    }

    private fun ensureConnected() {
        val s = sock
        if (s != null && s.isConnected && !s.isClosed && output != null && input != null) return
        connect()
    }

    private fun connect() {
        dropConnection()
        val s = Socket()
        try {
            s.connect(java.net.InetSocketAddress(HOST, PORT), CONNECT_TIMEOUT)
            s.soTimeout = READ_TIMEOUT
            val out = DataOutputStream(s.getOutputStream())
            val inp = DataInputStream(s.getInputStream())
            authenticate(out, inp)
            sock   = s
            output = out
            input  = inp
            streamId.set(1)
            Log.i(TAG, "ADB connection established")
        } catch (e: Exception) {
            runCatching { s.close() }
            throw e
        }
    }

    private fun dropConnection() {
        runCatching { sock?.close() }
        sock = null; output = null; input = null
    }

    // ── ADB auth handshake ────────────────────────────────────────────────────

    private fun authenticate(out: DataOutputStream, inp: DataInputStream) {
        send(out, CMD_CNXN, ADB_VERSION, MAX_DATA,
             "host::\u0000".toByteArray())

        var triedSignature = false
        var sentPubKey     = false
        var attempts       = 0
        while (attempts++ < 6) {
            val m = recv(inp) ?: throw AdbException("Connection closed during auth")
            when (m.cmd) {
                CMD_CNXN -> return   // authenticated (either via signature or after dialog approval)

                CMD_AUTH -> {
                    if (m.arg0 != AUTH_TOKEN) throw AdbException("Unexpected AUTH type ${m.arg0}")
                    when {
                        !triedSignature -> {
                            // Try signature first — instant success if key is already in adb_keys
                            val sig = signToken(m.data)
                                ?: throw AdbException("Cannot sign: private key missing")
                            send(out, CMD_AUTH, AUTH_SIGNATURE, 0, sig)
                            triedSignature = true
                        }
                        !sentPubKey -> {
                            val pubKey = adbPublicKeyBytes
                                ?: throw AdbException("No ADB public key — key generation failed")
                            Log.i(TAG, "Sending RSA public key — waiting for dialog approval")
                            send(out, CMD_AUTH, AUTH_RSAPUBLICKEY, 0, pubKey)
                            sentPubKey = true
                        }
                        else -> {
                            // adbd sent a fresh token after dialog approval — sign it
                            val sig = signToken(m.data)
                                ?: throw AdbException("Auth rejected after dialog")
                            send(out, CMD_AUTH, AUTH_SIGNATURE, 0, sig)
                        }
                    }
                }

                else -> throw AdbException("Unexpected 0x${m.cmd.toString(16)} during auth")
            }
        }
        throw AdbException("Auth loop exceeded")
    }

    // ADB protocol uses SHA1withRSA — adbd verifies with RSA_verify(NID_sha1, ...)
    private fun signToken(token: ByteArray): ByteArray? =
        runCatching {
            Signature.getInstance("SHA1withRSA").apply {
                initSign(privateKey)
                update(token)
            }.sign()
        }.onFailure { Log.w(TAG, "Sign error: $it") }.getOrNull()

    // ── Shell channel ─────────────────────────────────────────────────────────

    private fun execShell(out: DataOutputStream, inp: DataInputStream, cmd: String): String {
        val localId = streamId.getAndIncrement()
        send(out, CMD_OPEN, localId, 0, "shell:$cmd\u0000".toByteArray())

        val sb = StringBuilder()
        while (true) {
            val m = recv(inp) ?: break
            when (m.cmd) {
                CMD_OKAY -> Unit
                CMD_WRTE -> {
                    sb.append(String(m.data, Charsets.UTF_8))
                    send(out, CMD_OKAY, localId, m.arg0, ByteArray(0))
                }
                CMD_CLSE -> {
                    // Acknowledge close so adbd frees the stream slot on its side
                    runCatching { send(out, CMD_CLSE, localId, m.arg0, ByteArray(0)) }
                    break
                }
            }
        }
        return sb.toString().trim()
    }

    // ── Wire encoding ─────────────────────────────────────────────────────────

    private data class Msg(val cmd: Int, val arg0: Int, val arg1: Int, val data: ByteArray)

    private fun send(out: DataOutputStream, cmd: Int, arg0: Int, arg1: Int, data: ByteArray) {
        val crc = CRC32().also { it.update(data) }.value.toInt()
        val buf = ByteBuffer.allocate(24 + data.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(cmd); buf.putInt(arg0); buf.putInt(arg1)
        buf.putInt(data.size); buf.putInt(crc); buf.putInt(cmd xor 0xFFFFFFFF.toInt())
        if (data.isNotEmpty()) buf.put(data)
        out.write(buf.array()); out.flush()
    }

    private fun recv(inp: DataInputStream): Msg? =
        runCatching {
            val h = ByteArray(24).also { inp.readFully(it) }
            val b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN)
            val cmd = b.int; val arg0 = b.int; val arg1 = b.int
            val len = b.int; b.int; b.int   // skip crc, magic
            // Bound the length to prevent OOM on corrupted / malicious packets.
            // Valid adbd frames never exceed MAX_DATA.
            if (len < 0 || len > MAX_DATA) throw AdbException("Invalid frame length: $len")
            val data = if (len > 0) ByteArray(len).also { inp.readFully(it) } else ByteArray(0)
            Msg(cmd, arg0, arg1, data)
        }.onFailure { if (it !is SocketTimeoutException) Log.w(TAG, "recv: $it") }.getOrNull()

    class AdbException(msg: String) : Exception(msg)
}
