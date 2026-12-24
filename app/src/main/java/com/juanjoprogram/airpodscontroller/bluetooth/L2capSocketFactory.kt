package com.juanjoprogram.airpodscontroller.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.os.ParcelUuid
import com.juanjoprogram.airpodscontroller.diagnostics.DiagnosticLog
import java.lang.reflect.InvocationTargetException
import java.util.UUID
import org.lsposed.hiddenapibypass.HiddenApiBypass

/** Forma de crear un socket. [create] no conecta y puede lanzar excepción. */
class L2capStrategy(val name: String, val secure: Boolean = true, val create: () -> BluetoothSocket)

/**
 * Sockets L2CAP clásicos (BR/EDR) mediante API ocultas. La API pública createL2capChannel
 * es solo LE y no sirve para AAP.
 */
// Reflexión sobre API privadas: no hay alternativa pública para L2CAP clásico sin root.
@SuppressLint("PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi", "SoonBlockedPrivateApi")
class L2capSocketFactory(private val log: DiagnosticLog) {

    init {
        val ok = runCatching { HiddenApiBypass.addHiddenApiExemptions("Landroid/bluetooth/") }
        log.add("Exención de API ocultas: ${ok.getOrElse { it.toString() }}")
    }

    fun strategies(adapter: BluetoothAdapter, device: BluetoothDevice): List<L2capStrategy> {
        val uuid = ParcelUuid(AAP_UUID)
        val int = Int::class.javaPrimitiveType!!
        val bool = Boolean::class.javaPrimitiveType!!
        val dev = BluetoothDevice::class.java
        val puid = ParcelUuid::class.java

        fun method(name: String, secure: Boolean = true) = L2capStrategy("$name($PSM)", secure) {
            unwrap { dev.getDeclaredMethod(name, int).apply { isAccessible = true }.invoke(device, PSM) as BluetoothSocket }
        }

        fun constructor(name: String, types: Array<Class<*>>, args: Array<Any>) = L2capStrategy(name) {
            unwrap {
                BluetoothSocket::class.java.getDeclaredConstructor(*types)
                    .apply { isAccessible = true }
                    .newInstance(*args)
            }
        }

        return listOf(
            method("createInsecureL2capSocket", secure = false),
            method("createL2capSocket"),
            constructor(
                "ctor(adapter,device,type,auth,encrypt,psm,uuid)",
                arrayOf(BluetoothAdapter::class.java, dev, int, bool, bool, int, puid),
                arrayOf(adapter, device, TYPE_L2CAP, true, true, PSM, uuid),
            ),
            constructor(
                "ctor(device,type,auth,encrypt,psm,uuid)",
                arrayOf(dev, int, bool, bool, int, puid),
                arrayOf(device, TYPE_L2CAP, true, true, PSM, uuid),
            ),
            constructor(
                "ctor(device,type,fd,auth,encrypt,psm,uuid)",
                arrayOf(dev, int, int, bool, bool, int, puid),
                arrayOf(device, TYPE_L2CAP, -1, true, true, PSM, uuid),
            ),
            constructor(
                "ctor(type,fd,auth,encrypt,device,psm,uuid)",
                arrayOf(int, int, bool, bool, dev, int, puid),
                arrayOf(TYPE_L2CAP, -1, true, true, device, PSM, uuid),
            ),
        )
    }

    /** Firmas de constructores presentes en este equipo, para el diagnóstico. */
    fun availableConstructors(): List<String> = runCatching {
        BluetoothSocket::class.java.declaredConstructors.map { c ->
            c.parameterTypes.joinToString(",", "(", ")") { it.simpleName }
        }
    }.getOrElse { listOf("No disponibles: $it") }

    private fun <T> unwrap(block: () -> T): T = try {
        block()
    } catch (e: InvocationTargetException) {
        throw e.cause ?: e
    }

    companion object {
        const val PSM = 0x1001
        private const val TYPE_L2CAP = 3
        val AAP_UUID: UUID = UUID.fromString("74ec2172-0bad-4d01-8f77-997b2be0722a")
    }
}
