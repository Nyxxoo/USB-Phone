package com.volty.drive.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.Looper
import android.os.RemoteException
import android.widget.Toast
import com.volty.drive.IShellService
import rikka.shizuku.Shizuku
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Shizuku status, permission flow and the user service that runs shell commands.
 *
 * The service is a Shizuku user service: Shizuku starts [ShellService] in its own
 * process with the shell uid, and hands back the binder behind [IShellService].
 * There is no root involved; commands run as uid 2000 (shell).
 */
object ShizukuShell {
    private const val REQUEST_CODE = 6101
    private const val BIND_WAIT_MS = 8000L

    @Volatile private var shell: IShellService? = null
    @Volatile private var binding = false
    @Volatile private var listenersReady = false
    private var appContext: Context? = null
    private var args: Shizuku.UserServiceArgs? = null
    private var connection: ServiceConnection? = null
    private val observers = CopyOnWriteArraySet<() -> Unit>()

    fun init(context: Context) {
        appContext = context.applicationContext
        if (listenersReady) return
        listenersReady = true
        try {
            Shizuku.addBinderReceivedListenerSticky(object : Shizuku.OnBinderReceivedListener {
                override fun onBinderReceived() {
                    notifyObservers()
                }
            })
            Shizuku.addBinderDeadListener(object : Shizuku.OnBinderDeadListener {
                override fun onBinderDead() {
                    shell = null
                    binding = false
                    notifyObservers()
                }
            })
            Shizuku.addRequestPermissionResultListener(object : Shizuku.OnRequestPermissionResultListener {
                override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                    if (requestCode == REQUEST_CODE && grantResult == PackageManager.PERMISSION_GRANTED) {
                        bindService()
                    }
                    notifyObservers()
                }
            })
        } catch (_: Throwable) {
            listenersReady = false
        }
    }

    fun addObserver(observer: () -> Unit) {
        observers.add(observer)
    }

    fun removeObserver(observer: () -> Unit) {
        observers.remove(observer)
    }

    private fun notifyObservers() {
        for (observer in observers) {
            runCatching { observer() }
        }
    }

    fun binderAlive(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    fun permissionGranted(): Boolean = try {
        binderAlive() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    fun uidText(): String = try {
        if (binderAlive()) Shizuku.getUid().toString() else "unavailable"
    } catch (e: Throwable) {
        "unavailable (${e.javaClass.simpleName})"
    }

    fun statusText(): String = when {
        !binderAlive() -> "Shizuku: not running. Start the Shizuku app, then come back and refresh."
        !permissionGranted() -> "Shizuku: running, permission not granted yet."
        shell != null -> "Shizuku: connected. Shell service ready, uid ${uidText()}."
        else -> "Shizuku: running, permission granted. Shell service is starting."
    }

    fun requestPermission(context: Context) {
        if (!binderAlive()) {
            Toast.makeText(context, "Start Shizuku first, then retry.", Toast.LENGTH_LONG).show()
            return
        }
        if (permissionGranted()) {
            bindService()
            Toast.makeText(context, "Shizuku permission already granted.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            Shizuku.requestPermission(REQUEST_CODE)
        } catch (e: Throwable) {
            Toast.makeText(context, "Shizuku error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    /** Binds the user service once. Safe to call repeatedly. */
    fun bindService() {
        val context = appContext ?: return
        if (shell != null || binding) return
        if (!permissionGranted()) return
        try {
            val component = ComponentName(context.packageName, ShellService::class.java.name)
            val serviceArgs = Shizuku.UserServiceArgs(component)
                .daemon(false)
                .processNameSuffix("shell")
                .debuggable(isDebuggable(context))
                .version(versionCode(context))
            val serviceConnection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                    shell = try {
                        IShellService.Stub.asInterface(binder)
                    } catch (_: Throwable) {
                        null
                    }
                    binding = false
                    notifyObservers()
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    shell = null
                    binding = false
                    notifyObservers()
                }
            }
            args = serviceArgs
            connection = serviceConnection
            binding = Shizuku.bindUserService(serviceArgs, serviceConnection)
            if (!binding) {
                args = null
                connection = null
            }
        } catch (e: Throwable) {
            binding = false
            args = null
            connection = null
            shell = null
        }
    }

    fun release() {
        val serviceArgs = args
        val serviceConnection = connection
        args = null
        connection = null
        shell = null
        binding = false
        if (serviceArgs != null && serviceConnection != null) {
            runCatching { Shizuku.unbindUserService(serviceArgs, serviceConnection, true) }
        }
    }

    /**
     * Runs a command as the shell user and returns stdout+stderr.
     * Must not be called on the main thread: it waits for the service to bind.
     */
    fun exec(cmd: String): String {
        if (!binderAlive()) return "Shizuku is not running."
        if (!permissionGranted()) return "Shizuku permission is not granted."
        if (Looper.myLooper() == Looper.getMainLooper()) return "exec() must run off the main thread."
        if (shell == null) {
            bindService()
            val deadline = System.currentTimeMillis() + BIND_WAIT_MS
            while (shell == null && System.currentTimeMillis() < deadline) {
                try {
                    Thread.sleep(120)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    break
                }
            }
        }
        val service = shell ?: return "Shizuku shell service did not start. ${statusText()}"
        return try {
            service.exec(cmd) ?: ""
        } catch (e: RemoteException) {
            shell = null
            "RemoteException: ${e.message}"
        } catch (e: Throwable) {
            "Error: ${e.javaClass.simpleName}: ${e.message}"
        }
    }

    private fun isDebuggable(context: Context): Boolean =
        (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

    private fun versionCode(context: Context): Int = try {
        context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode.toInt()
    } catch (_: Throwable) {
        1
    }
}
