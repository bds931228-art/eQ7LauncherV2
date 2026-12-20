package com.chery.eq7.launcher.data

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Log
import com.chery.eq7.launcher.model.GearState
import com.chery.eq7.launcher.model.TurnSignal
import java.lang.reflect.Method
import java.lang.reflect.Proxy

/**
 * Reflection wrapper around Android 9 (API 28) android.car.Car / CarPropertyManager.
 * Compiles cleanly against standard public Android SDK 33 while connecting to the real
 * Automotive VHAL service on Chery eQ7 firmware at runtime.
 */
class CarApiDataSource(
    private val context: Context,
    private val onUpdate: (CarSnapshotUpdate) -> Unit
) {
    data class CarSnapshotUpdate(
        val vhalConnected: Boolean,
        val statusMessage: String,
        val speedKmh: Float? = null,
        val powerKw: Float? = null,
        val batteryPercent: Float? = null,
        val rangeKm: Float? = null,
        val gear: GearState? = null,
        val turnSignal: TurnSignal? = null,
        val outsideTempC: Float? = null,
        val tireFlKpa: Float? = null,
        val tireFrKpa: Float? = null,
        val tireRlKpa: Float? = null,
        val tireRrKpa: Float? = null
    )

    companion object {
        private const val TAG = "CheryEQ7CarAPI"

        // Standard AOSP VehiclePropertyIds (Android 9 / API 28 VHAL 2.0)
        const val PERF_VEHICLE_SPEED = 0x11600207
        const val GEAR_SELECTION = 0x11400400
        const val CURRENT_GEAR = 0x11400401
        const val TURN_SIGNAL_STATE = 0x11400408
        const val RANGE_REMAINING = 0x11600308
        const val EV_BATTERY_LEVEL = 0x11600309
        const val INFO_EV_BATTERY_CAPACITY = 0x11600106
        const val EV_BATTERY_INSTANTANEOUS_CHARGE_RATE = 0x1160030C
        const val ENV_OUTSIDE_TEMPERATURE = 0x11600703
        const val TIRE_PRESSURE = 0x17600309

        // VehicleAreaWheel bitmasks
        const val WHEEL_LEFT_FRONT = 0x01
        const val WHEEL_RIGHT_FRONT = 0x02
        const val WHEEL_LEFT_REAR = 0x04
        const val WHEEL_RIGHT_REAR = 0x08

        // VehicleGear bitmasks
        const val GEAR_NEUTRAL = 0x0001
        const val GEAR_REVERSE = 0x0002
        const val GEAR_PARK = 0x0004
        const val GEAR_DRIVE = 0x0008

        // VehicleTurnSignal
        const val TURN_NONE = 0x00
        const val TURN_RIGHT = 0x01
        const val TURN_LEFT = 0x02
    }

    private var carInstance: Any? = null
    var propertyManager: Any? = null
        private set

    private var getPropertyMethod: Method? = null
    private var batteryCapacityWh: Float? = null
    private var pollThread: HandlerThread? = null
    private var pollHandler: Handler? = null
    private var started = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            try {
                val car = carInstance ?: return
                val getCarManager = car.javaClass.getMethod("getCarManager", String::class.java)
                val pm = getCarManager.invoke(car, "property")
                propertyManager = pm
                if (pm == null) {
                    emitStatus(false, "CarPropertyManager unavailable")
                    return
                }
                cachePropertyMethods(pm)
                registerDynamicListener(pm)
                startPolling()
                emitStatus(true, "Connected to Android Car VHAL")
            } catch (t: Throwable) {
                Log.w(TAG, "Car service setup failed", t)
                emitStatus(false, "VHAL error: ${t.message}")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            propertyManager = null
            stopPolling()
            emitStatus(false, "Car VHAL disconnected")
        }
    }

    fun start() {
        if (started) return
        started = true
        try {
            val carClass = Class.forName("android.car.Car")
            // API 28 signature: Car.createCar(Context, ServiceConnection)
            val createCar = carClass.getMethod(
                "createCar",
                Context::class.java,
                ServiceConnection::class.java
            )
            carInstance = createCar.invoke(null, context, serviceConnection)
            val connectMethod = carClass.getMethod("connect")
            connectMethod.invoke(carInstance)
        } catch (cnfe: ClassNotFoundException) {
            emitStatus(false, "android.car service not present on this device")
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to bind android.car", t)
            emitStatus(false, "Car bind unavailable: ${t.javaClass.simpleName}")
        }
    }

    fun stop() {
        started = false
        stopPolling()
        try {
            carInstance?.javaClass?.getMethod("disconnect")?.invoke(carInstance)
        } catch (_: Throwable) {
        }
        carInstance = null
        propertyManager = null
    }

    private fun cachePropertyMethods(pm: Any) {
        getPropertyMethod = runCatching {
            pm.javaClass.getMethod("getProperty", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        }.getOrNull()
    }

    private fun registerDynamicListener(pm: Any) {
        val ids = listOf(
            PERF_VEHICLE_SPEED,
            GEAR_SELECTION,
            CURRENT_GEAR,
            TURN_SIGNAL_STATE,
            EV_BATTERY_LEVEL,
            RANGE_REMAINING,
            EV_BATTERY_INSTANTANEOUS_CHARGE_RATE,
            ENV_OUTSIDE_TEMPERATURE,
            TIRE_PRESSURE
        )
        try {
            val listenerClass =
                Class.forName("android.car.hardware.property.CarPropertyManager\$CarPropertyEventListener")
            val proxy = Proxy.newProxyInstance(
                listenerClass.classLoader,
                arrayOf(listenerClass)
            ) { _, method, _ ->
                if (method.name == "onChangeEvent") {
                    pollOnce()
                }
                null
            }
            val reg = pm.javaClass.getMethod(
                "registerListener",
                listenerClass,
                Int::class.javaPrimitiveType,
                Float::class.javaPrimitiveType
            )
            for (id in ids) {
                runCatching { reg.invoke(pm, proxy, id, 0f) }
            }
        } catch (t: Throwable) {
            Log.i(TAG, "Event listener fallback to polling: ${t.message}")
        }
    }

    private fun startPolling() {
        if (pollThread != null) return
        pollThread = HandlerThread("chery-vhal-poll").also { it.start() }
        pollHandler = Handler(pollThread!!.looper)
        val runnable = object : Runnable {
            override fun run() {
                if (!started) return
                pollOnce()
                pollHandler?.postDelayed(this, 150L)
            }
        }
        pollHandler?.post(runnable)
    }

    private fun stopPolling() {
        pollHandler?.removeCallbacksAndMessages(null)
        pollHandler = null
        pollThread?.quitSafely()
        pollThread = null
    }

    private fun readPropertyRaw(propId: Int, areaId: Int = 0): Any? {
        val pm = propertyManager ?: return null
        val getter = getPropertyMethod ?: return null
        return try {
            val cpv = getter.invoke(pm, propId, areaId) ?: return null
            val getValue = cpv.javaClass.getMethod("getValue")
            getValue.invoke(cpv)
        } catch (_: Throwable) {
            null
        }
    }

    private fun asFloat(raw: Any?): Float? = when (raw) {
        is Float -> if (raw.isNaN() || raw.isInfinite()) null else raw
        is Double -> if (raw.isNaN() || raw.isInfinite()) null else raw.toFloat()
        is Int -> raw.toFloat()
        is Long -> raw.toFloat()
        else -> null
    }

    private fun asInt(raw: Any?): Int? = when (raw) {
        is Int -> raw
        is Long -> raw.toInt()
        is Short -> raw.toInt()
        is Float -> raw.toInt()
        else -> null
    }

    private fun pollOnce() {
        if (propertyManager == null) return

        // Speed: AOSP VHAL PERF_VEHICLE_SPEED is m/s -> km/h
        val speedMs = asFloat(readPropertyRaw(PERF_VEHICLE_SPEED))
        val speedKmh = speedMs?.let { kotlin.math.abs(it) * 3.6f }

        // Battery capacity & level
        if (batteryCapacityWh == null) {
            batteryCapacityWh = asFloat(readPropertyRaw(INFO_EV_BATTERY_CAPACITY))
        }
        val rawBattery = asFloat(readPropertyRaw(EV_BATTERY_LEVEL))
        val batteryPct = when {
            rawBattery == null -> null
            batteryCapacityWh != null && batteryCapacityWh!! > 100f ->
                ((rawBattery / batteryCapacityWh!!) * 100f).coerceIn(0f, 100f)
            rawBattery in 0f..100f -> rawBattery
            else -> null
        }

        // Range remaining: meters -> km
        val rangeRaw = asFloat(readPropertyRaw(RANGE_REMAINING))
        val rangeKm = rangeRaw?.let { if (it > 1500f) it / 1000f else it }

        // Instantaneous charge rate: AOSP mW (+charge/regen, -discharge) -> kW (+pedal, -regen)
        val rawMw = asFloat(readPropertyRaw(EV_BATTERY_INSTANTANEOUS_CHARGE_RATE))
        val powerKw = rawMw?.let { -(it / 1_000_000f) }

        // Gear
        val rawGear = asInt(readPropertyRaw(GEAR_SELECTION)) ?: asInt(readPropertyRaw(CURRENT_GEAR))
        val gear = when (rawGear) {
            GEAR_PARK -> GearState.P
            GEAR_REVERSE -> GearState.R
            GEAR_NEUTRAL -> GearState.N
            GEAR_DRIVE -> GearState.D
            else -> null
        }

        // Turn signal
        val rawTurn = asInt(readPropertyRaw(TURN_SIGNAL_STATE))
        val turn = when (rawTurn) {
            TURN_LEFT -> TurnSignal.LEFT
            TURN_RIGHT -> TurnSignal.RIGHT
            TURN_NONE -> TurnSignal.NONE
            else -> null
        }

        val tempC = asFloat(readPropertyRaw(ENV_OUTSIDE_TEMPERATURE))
        val fl = asFloat(readPropertyRaw(TIRE_PRESSURE, WHEEL_LEFT_FRONT))
        val fr = asFloat(readPropertyRaw(TIRE_PRESSURE, WHEEL_RIGHT_FRONT))
        val rl = asFloat(readPropertyRaw(TIRE_PRESSURE, WHEEL_LEFT_REAR))
        val rr = asFloat(readPropertyRaw(TIRE_PRESSURE, WHEEL_RIGHT_REAR))

        onUpdate(
            CarSnapshotUpdate(
                vhalConnected = true,
                statusMessage = "VHAL Live",
                speedKmh = speedKmh,
                powerKw = powerKw,
                batteryPercent = batteryPct,
                rangeKm = rangeKm,
                gear = gear,
                turnSignal = turn,
                outsideTempC = tempC,
                tireFlKpa = fl,
                tireFrKpa = fr,
                tireRlKpa = rl,
                tireRrKpa = rr
            )
        )
    }

    private fun emitStatus(connected: Boolean, msg: String) {
        onUpdate(CarSnapshotUpdate(vhalConnected = connected, statusMessage = msg))
    }
}
