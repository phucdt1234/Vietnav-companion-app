package com.yvii.vietnav.wazemod

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Parcel
import android.os.RemoteException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Client for the Waze Mod external data API (com.waze.gw.WazeModDataService,
 * action com.wazemod.api.action.BIND, exported by the mod APK).
 *
 * The mod speaks a raw Binder protocol instead of a published AIDL:
 *   interface descriptor  "com.wazemod.api.IWazeModData"
 *   transact 2 = GET_API_VERSION     (no request payload)
 *   transact 3 = GET_SNAPSHOT        (reply carries a Bundle)
 *   transact 4 = REGISTER_LISTENER   (request carries a strong binder)
 *   transact 5 = UNREGISTER_LISTENER (request carries the same binder)
 * Pushes arrive on the registered binder:
 *   interface descriptor  "com.wazemod.api.IWazeModListener"
 *   transact 2 = ON_UPDATE (Bundle snapshot, one-way)
 *   transact 3 = ON_REVOKED
 * Every call is gated by the mod's per-package grant; a missing grant makes
 * readException() throw SecurityException (surfaced as [Listener.onNeedsConsent]).
 */
class WazeModClient(
    private val context: Context,
    private val callbacks: Handler
) {
    interface Listener {
        fun onSnapshot(snapshot: Bundle)
        fun onRevoked()
        fun onNeedsConsent()
        fun onState(state: String)
    }

    var listener: Listener? = null
    private var remote: IBinder? = null
    private val bound = AtomicBoolean(false)
    private val registered = AtomicBoolean(false)
    private val latestSnapshot = AtomicReference<Bundle?>(null)
    private val updateScheduled = AtomicBoolean(false)

    private val snapshotRunnable = Runnable {
        updateScheduled.set(false)
        val snapshot = latestSnapshot.getAndSet(null)
        if (snapshot != null) {
            listener?.onSnapshot(snapshot)
        }
    }

    private val listenerBinder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            when (code) {
                TX_ON_UPDATE -> {
                    try {
                        data.enforceInterface(LISTENER_DESCRIPTOR)
                    } catch (_: SecurityException) {
                        return false
                    }
                    data.readInt() // has-value flag written before the Bundle
                    val snapshot = data.readBundle(WazeModClient::class.java.classLoader)
                    if (snapshot != null) {
                        latestSnapshot.set(snapshot)
                        if (updateScheduled.compareAndSet(false, true)) {
                            callbacks.post(snapshotRunnable)
                        }
                    }
                    return true
                }
                TX_ON_REVOKED -> {
                    callbacks.post { listener?.onRevoked() }
                    return true
                }
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            remote = service
            publish("WazeMod: đã kết nối service")
            register()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            remote = null
            registered.set(false)
            latestSnapshot.set(null)
            updateScheduled.set(false)
            callbacks.removeCallbacks(snapshotRunnable)
            publish("WazeMod: Waze đã ngắt, chờ kết nối lại…")
        }
    }

    fun bind() {
        if (bound.get()) {
            recheck()
            return
        }
        val intent = Intent(BIND_ACTION).setPackage(WAZE_PACKAGE)
        val resolve = context.packageManager.resolveService(intent, 0)
        if (resolve == null) {
            publish("WazeMod: không tìm thấy (cài đặt Waze Mod?)")
            return
        }
        val ok = try {
            context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        } catch (_: SecurityException) {
            false
        }
        if (ok) {
            bound.set(true)
            publish("WazeMod: đang kết nối…")
        } else {
            publish("WazeMod: bind thất bại")
        }
    }

    fun recheck() {
        if (bound.get() && remote != null && !registered.get()) {
            register()
        }
    }

    fun unbind() {
        latestSnapshot.set(null)
        updateScheduled.set(false)
        callbacks.removeCallbacks(snapshotRunnable)
        if (bound.compareAndSet(true, false)) {
            unregister()
            try {
                context.unbindService(connection)
            } catch (_: IllegalArgumentException) {
            }
            remote = null
            registered.set(false)
        }
    }

    val isActive: Boolean
        get() = bound.get() && registered.get()

    private fun register() {
        val binder = remote ?: return
        val request = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            request.writeInterfaceToken(DESCRIPTOR)
            request.writeStrongBinder(listenerBinder)
            binder.transact(TX_REGISTER_LISTENER, request, reply, 0)
            reply.readException()
            registered.set(true)
            publish("WazeMod: đang nhận dữ liệu dẫn đường")
        } catch (e: SecurityException) {
            registered.set(false)
            publish("WazeMod: cần được cấp quyền trong Waze Mod")
            callbacks.post { listener?.onNeedsConsent() }
        } catch (e: RemoteException) {
            registered.set(false)
            publish("WazeMod: đăng ký thất bại (${e.message})")
        } finally {
            request.recycle()
            reply.recycle()
        }
    }

    private fun unregister() {
        val binder = remote ?: return
        val request = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            request.writeInterfaceToken(DESCRIPTOR)
            request.writeStrongBinder(listenerBinder)
            binder.transact(TX_UNREGISTER_LISTENER, request, reply, 0)
            reply.readException()
        } catch (_: Exception) {
        } finally {
            request.recycle()
            reply.recycle()
        }
    }

    private fun publish(state: String) {
        callbacks.post { listener?.onState(state) }
    }

    companion object {
        const val WAZE_PACKAGE = "com.waze"
        const val BIND_ACTION = "com.wazemod.api.action.BIND"
        const val REQUEST_ACCESS_ACTION = "com.wazemod.api.action.REQUEST_ACCESS"

        private const val DESCRIPTOR = "com.wazemod.api.IWazeModData"
        private const val LISTENER_DESCRIPTOR = "com.wazemod.api.IWazeModListener"
        private const val TX_REGISTER_LISTENER = 4
        private const val TX_UNREGISTER_LISTENER = 5
        private const val TX_ON_UPDATE = 2
        private const val TX_ON_REVOKED = 3
    }
}
