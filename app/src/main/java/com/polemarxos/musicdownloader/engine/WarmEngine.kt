package com.polemarxos.musicdownloader.engine

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.atomic.AtomicLong

/**
 * The download engine kept running for playing: yt-dlp, loaded once.
 *
 * Starting yt-dlp on a phone means starting Python and loading all of yt-dlp – several seconds, every time.
 * Here a few Python processes stay open with yt-dlp already loaded; a look-up is one line in and one line
 * out, so only YouTube's own part is left. It runs the same bundled Python and yt-dlp as the engine
 * (youtubedl-android), with the same settings as its command line. If it can't start, the caller uses the
 * normal engine.
 */
object WarmEngine {
    private const val MAX_WORKERS = 3

    /** Reads one JSON request per line, answers one JSON line: yt-dlp's -j output, or the error. */
    private val SCRIPT = """
import sys, os, json
proto = os.fdopen(os.dup(1), 'w')
os.dup2(2, 1)
sys.stdout = sys.stderr
sys.path.insert(0, sys.argv[1])
import yt_dlp
proto.write(json.dumps({'ready': True, 'version': yt_dlp.version.__version__}) + '\n'); proto.flush()
for line in sys.stdin:
    req = {}
    try:
        req = json.loads(line)
        _, _, urls, opts = yt_dlp.parse_options(req['args'])
        opts['quiet'] = True
        opts['forcejson'] = False
        with yt_dlp.YoutubeDL(opts) as y:
            info = y.sanitize_info(y.extract_info(urls[0], download=False))
        out = {'id': req.get('id'), 'ok': True, 'info': info}
    except BaseException as e:
        out = {'id': req.get('id'), 'ok': False, 'error': str(e)[-600:]}
    proto.write(json.dumps(out) + '\n'); proto.flush()
""".trimIndent()

    private class Worker(val process: Process) {
        val input = OutputStreamWriter(process.outputStream, Charsets.UTF_8)
        val output = BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8), 1 shl 16)
        val lock = Mutex()
        @Volatile var busy = false
        /** Process.isAlive needs Android 8; exitValue() throws while it still runs. */
        val alive: Boolean
            get() = try {
                process.exitValue()
                false
            } catch (_: IllegalThreadStateException) {
                true
            }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val workers = mutableListOf<Worker>()
    private val poolLock = Mutex()
    private val ids = AtomicLong()
    @Volatile private var broken = false

    /** Shown in the playing check. */
    @Volatile var status: String = "not started yet"
        private set

    /** False once it couldn't start (then the normal engine is used). */
    val usable get() = !broken
    @Volatile private var context: Context? = null

    /** Starts the first worker in the background (after the engine is ready and up to date). */
    fun prestart(ctx: Context) {
        context = ctx.applicationContext
        if (broken) return
        scope.launch {
            runCatching { poolLock.withLock { if (workers.none { it.alive }) workers += start() } }
                .onFailure { status = "not available: ${it.message}" }
        }
    }

    /** After a yt-dlp update: the next look-ups use new workers with the new version. */
    fun restart() {
        scope.launch {
            poolLock.withLock {
                workers.forEach { runCatching { it.process.destroy() } }
                workers.clear()
            }
            context?.let { prestart(it) }
        }
    }

    /**
     * Runs yt-dlp with [args] (command-line options and the link last) and returns its -j output.
     * Throws when the worker can't be used (then the caller uses the normal engine) or yt-dlp failed.
     */
    suspend fun extract(args: List<String>): String {
        if (broken) throw IllegalStateException("warm engine not available")
        val w = take()
        val result = CompletableDeferred<String>()
        // The worker finishes its job even if the caller gives up (it can't be interrupted halfway);
        // it is only free again afterwards, so the next tap gets another worker meanwhile.
        scope.launch {
            try {
                result.complete(ask(w, args))
            } catch (e: Throwable) {
                result.completeExceptionally(e)
            } finally {
                w.busy = false
                if (!w.alive) poolLock.withLock { workers.remove(w) }
            }
        }
        return result.await()
    }

    private suspend fun take(): Worker {
        while (true) {
            poolLock.withLock {
                workers.removeAll { !it.alive }
                workers.firstOrNull { !it.busy }?.let { it.busy = true; return it }
                if (workers.size < MAX_WORKERS) {
                    val w = try {
                        start()
                    } catch (e: Throwable) {
                        broken = true
                        status = "not available: ${e.message}"
                        Log.w("WarmEngine", "can't start: ${e.message}")
                        throw e
                    }
                    w.busy = true
                    workers += w
                    return w
                }
            }
            kotlinx.coroutines.delay(50)
        }
    }

    private fun ask(w: Worker, args: List<String>): String {
        val id = ids.incrementAndGet()
        val req = JSONObject().put("id", id).put("args", JSONArray(args))
        w.input.write(req.toString() + "\n")
        w.input.flush()
        while (true) {
            val line = w.output.readLine() ?: run {
                w.process.destroy()
                throw IllegalStateException("warm engine stopped")
            }
            if (!line.startsWith("{")) continue
            val o = JSONObject(line)
            if (o.optLong("id", -1) != id) continue // an answer for an earlier, abandoned request
            if (!o.optBoolean("ok")) throw YtDlpError(o.optString("error", "yt-dlp failed"))
            return o.getJSONObject("info").toString()
        }
    }

    /** Starts Python with yt-dlp loaded – the same files and settings youtubedl-android uses. */
    private fun start(): Worker {
        val ctx = context ?: throw IllegalStateException("not started")
        val base = File(ctx.noBackupFilesDir, "youtubedl-android")
        val packages = File(base, "packages")
        val pythonHome = File(packages, "python/usr")
        val python = File(ctx.applicationInfo.nativeLibraryDir, "libpython.so")
        val ytdlp = File(base, "yt-dlp/yt-dlp")
        if (!python.exists() || !ytdlp.exists() || !pythonHome.exists()) throw IllegalStateException("engine files missing")
        val pb = ProcessBuilder(python.absolutePath, "-u", "-c", SCRIPT, ytdlp.absolutePath)
        pb.environment().apply {
            put("LD_LIBRARY_PATH", "${packages}/python/usr/lib:${packages}/ffmpeg/usr/lib")
            put("SSL_CERT_FILE", File(pythonHome, "etc/tls/cert.pem").absolutePath)
            put("PATH", (System.getenv("PATH") ?: "") + ":" + ctx.applicationInfo.nativeLibraryDir)
            put("PYTHONHOME", pythonHome.absolutePath)
            put("HOME", pythonHome.absolutePath)
            put("TMPDIR", ctx.cacheDir.absolutePath)
        }
        val p = pb.start()
        // Keep Python's messages flowing (a full pipe would stop it); only the last ones matter.
        Thread {
            runCatching { p.errorStream.bufferedReader().forEachLine { Log.d("WarmEngine", it.take(300)) } }
        }.apply { isDaemon = true }.start()
        val w = Worker(p)
        val first = w.output.readLine()
        if (first == null || !first.contains("\"ready\"")) {
            p.destroy()
            throw IllegalStateException("warm engine didn't start")
        }
        Log.i("WarmEngine", "ready: $first")
        status = "running"
        return w
    }

    /** yt-dlp itself said no (the video, not the worker): no point asking the normal engine again. */
    class YtDlpError(message: String) : RuntimeException(message)

    /** The bundled QuickJS, which yt-dlp uses for YouTube's player code (as youtubedl-android passes it). */
    fun quickJs(ctx: Context): File = File(ctx.applicationInfo.nativeLibraryDir, "libqjs.so")
}
