package com.getcapacitor.community.stripe.terminal

import android.Manifest
import android.app.Activity
import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.util.Supplier
import com.getcapacitor.JSArray
import com.getcapacitor.JSObject
import com.getcapacitor.PluginCall
import com.getcapacitor.community.stripe.terminal.helper.TerminalMappers
import com.getcapacitor.community.stripe.terminal.models.EventNotifier
import com.getcapacitor.community.stripe.terminal.models.Executor
import com.google.android.gms.common.util.BiConsumer
import com.stripe.stripeterminal.Terminal
import com.stripe.stripeterminal.Terminal.Companion.init
import com.stripe.stripeterminal.Terminal.Companion.isInitialized
import com.stripe.stripeterminal.TerminalApplicationDelegate.onCreate
import com.stripe.stripeterminal.external.callable.Callback
import com.stripe.stripeterminal.external.callable.Cancelable
import com.stripe.stripeterminal.external.callable.DiscoveryListener
import com.stripe.stripeterminal.external.callable.InternetReaderListener
import com.stripe.stripeterminal.external.callable.MobileReaderListener
import com.stripe.stripeterminal.external.callable.PaymentIntentCallback
import com.stripe.stripeterminal.external.callable.ReaderCallback
import com.stripe.stripeterminal.external.callable.TapToPayReaderListener
import com.stripe.stripeterminal.external.callable.TerminalListener
import com.stripe.stripeterminal.external.callable.AppsOnDevicesListener
import com.stripe.stripeterminal.external.models.BatteryStatus
import com.stripe.stripeterminal.external.models.LocaleConfig
import com.stripe.stripeterminal.external.models.Cart
import com.stripe.stripeterminal.external.models.CartLineItem
import com.stripe.stripeterminal.external.models.CollectPaymentIntentConfiguration
import com.stripe.stripeterminal.external.models.ConnectionConfiguration
import com.stripe.stripeterminal.external.models.ConnectionStatus
import com.stripe.stripeterminal.external.models.DisconnectReason
import com.stripe.stripeterminal.external.models.DiscoveryConfiguration
import com.stripe.stripeterminal.external.models.PaymentIntent
import com.stripe.stripeterminal.external.models.PaymentStatus
import com.stripe.stripeterminal.external.models.Reader
import com.stripe.stripeterminal.external.models.ReaderDisplayMessage
import com.stripe.stripeterminal.external.models.ReaderEvent
import com.stripe.stripeterminal.external.models.ReaderInputOptions
import com.stripe.stripeterminal.external.models.ReaderSoftwareUpdate
import com.stripe.stripeterminal.external.models.TapUseCase
import com.stripe.stripeterminal.external.models.TestReaderUpdate
import com.stripe.stripeterminal.external.models.SimulatedCard
import com.stripe.stripeterminal.external.models.SimulatorConfiguration
import com.stripe.stripeterminal.external.models.TapToPayUxConfiguration
import com.stripe.stripeterminal.external.models.TerminalException
import com.stripe.stripeterminal.log.LogLevel
import org.json.JSONException
import org.json.JSONObject
import java.util.Objects

//import com.stripe.stripeterminal.external.callable.ReaderReconnectionListener;
class StripeTerminal(
    contextSupplier: Supplier<Context>,
    activitySupplier: Supplier<Activity>,
    eventNotifier: EventNotifier,
    pluginLogTag: String
) : Executor(
    contextSupplier,
    activitySupplier,
    eventNotifier,
    pluginLogTag,
    "StripeTerminalExecutor"
) {
    private var testReaderUpdate: TestReaderUpdate? = null

    private class DiscoveryToken

    private var tokenProvider: TokenProvider? = null
    private var discoveryCancelable: Cancelable? = null
    private var discoveryToken: DiscoveryToken? = null
    private var collectCancelable: Cancelable? = null
    private var installUpdateCancelable: Cancelable? = null
    private var cancelReaderConnectionCancellable: Cancelable? = null
    private var discoveredReadersList: List<Reader?>
    private var locationId: String? = null
    private var collectCall: PluginCall? = null
    private var confirmPaymentIntentCall: PluginCall? = null
    private val emptyObject = JSObject()
    private var isTest: Boolean? = null
    private var terminalConnectType: TerminalConnectTypes? = null
    private var paymentIntentInstance: PaymentIntent? = null

    private val terminalMappers = TerminalMappers()

    @Throws(TerminalException::class)
    fun initialize(call: PluginCall) {
        this.isTest = call.getBoolean("isTest", true)

        val bluetooth = BluetoothAdapter.getDefaultAdapter()
        if (!bluetooth.isEnabled) {
            if (ActivityCompat.checkSelfPermission(
                    contextSupplier.get(),
                    Manifest.permission.BLUETOOTH_CONNECT
                ) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                bluetooth.enable()
            }
        }

        activitySupplier.get()
            .runOnUiThread {
                onCreate((contextSupplier.get().applicationContext as Application))
                notifyListeners(TerminalEnumEvent.Loaded.webEventName, emptyObject)
                call.resolve()
            }
        val listener: TerminalListener = object : TerminalListener {
            override fun onConnectionStatusChange(status: ConnectionStatus) {
                notifyListeners(
                    TerminalEnumEvent.ConnectionStatusChange.webEventName,
                    JSObject().put("status", status.toString())
                )
            }

            override fun onPaymentStatusChange(status: PaymentStatus) {
                notifyListeners(
                    TerminalEnumEvent.PaymentStatusChange.webEventName,
                    JSObject().put("status", status.toString())
                )
            }
        }
        val logLevel = LogLevel.VERBOSE
        this.tokenProvider = TokenProvider(
            this.contextSupplier,
            call.getString("tokenProviderEndpoint", "")!!,
            BiConsumer { eventName: String, data: JSObject ->
                notifyListenersFunction.accept(eventName, data)
            }
        )
        if (!isInitialized()) {
            init(
                contextSupplier.get().applicationContext,
                logLevel,
                this.tokenProvider!!,
                listener,
                offlineListener = null,
                localeConfig = LocaleConfig.CardLanguagePreferenceIfAvailable
            )
        }
        Terminal.getInstance()
    }

    fun setConnectionToken(call: PluginCall) {
        tokenProvider!!.setConnectionToken(call)
    }

    fun setSimulatorConfiguration(call: PluginCall) {
        try {
            val update = when (val option = call.getString("update", "UPDATE_AVAILABLE")) {
                "UPDATE_AVAILABLE" -> TestReaderUpdate.available(setOf(ReaderSoftwareUpdate.UpdateComponent.FIRMWARE))
                "REQUIRED" -> TestReaderUpdate.required(setOf(ReaderSoftwareUpdate.UpdateComponent.FIRMWARE))
                "RANDOM" -> TestReaderUpdate.random()
                "LOW_BATTERY" -> TestReaderUpdate.lowBattery()
                "LOW_BATTERY_SUCCEED_CONNECT" -> TestReaderUpdate.lowBatterySucceedConnect()
                "NONE" -> null
                else -> throw IllegalArgumentException("Unknown reader update: $option")
            }
            Terminal.getInstance().simulatorConfiguration = SimulatorConfiguration(
                simulatedCard = SimulatedCard(call.getString("simulatedCard", "VISA")!!),
                simulatedTipAmount = call.getLong("simulatedTipAmount", null)
            )
            testReaderUpdate = update
            call.resolve()
        } catch (ex: Exception) {
            call.reject(ex.message)
        }
    }

    fun onDiscoverReaders(call: PluginCall) {
        if (ActivityCompat.checkSelfPermission(
                contextSupplier.get(),
                Manifest.permission.ACCESS_FINE_LOCATION
            ) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Log.d(this.logTag, "android.permission.ACCESS_FINE_LOCATION permission is not granted.")
            call.reject("android.permission.ACCESS_FINE_LOCATION permission is not granted.")
            return
        }

        this.locationId = call.getString("locationId")
        val config: DiscoveryConfiguration
        if (call.getString("type") == TerminalConnectTypes.TapToPay.webEventName) {
            config = DiscoveryConfiguration.TapToPayDiscoveryConfiguration(this.isTest!!)
            this.terminalConnectType = TerminalConnectTypes.TapToPay
        } else if (call.getString("type") == TerminalConnectTypes.Internet.webEventName) {
            config = DiscoveryConfiguration.InternetDiscoveryConfiguration(
                0,
                this.locationId,
                this.isTest!!
            )
            this.terminalConnectType = TerminalConnectTypes.Internet
        } else if (call.getString("type") == TerminalConnectTypes.Usb.webEventName) {
            config = DiscoveryConfiguration.UsbDiscoveryConfiguration(0, this.isTest!!)
            this.terminalConnectType = TerminalConnectTypes.Usb
        } else if (call.getString("type") == TerminalConnectTypes.Bluetooth.webEventName || call.getString(
                "type"
            ) == TerminalConnectTypes.Simulated.webEventName
        ) {
            config = DiscoveryConfiguration.BluetoothDiscoveryConfiguration(0, this.isTest!!)
            this.terminalConnectType = TerminalConnectTypes.Bluetooth
        } else if (call.getString("type") == TerminalConnectTypes.HandOff.webEventName) {
            config = DiscoveryConfiguration.AppsOnDevicesDiscoveryConfiguration()
            this.terminalConnectType = TerminalConnectTypes.HandOff
        } else {
            call.unimplemented(call.getString("type") + " is not support now")
            return
        }

        val token = DiscoveryToken()
        discoveryToken = token
        discoveryCancelable = Terminal.getInstance()
            .discoverReaders(
                config,
                object : DiscoveryListener {
                    override fun onUpdateDiscoveredReaders(readers: List<Reader>) {
                        Log.d(logTag, readers[0].serialNumber.toString())
                        discoveredReadersList = readers
                        val readersJSObject = JSArray()

                        val i = 0
                        for (reader in discoveredReadersList) {
                            readersJSObject.put(convertReaderInterface(reader).put("index", i.toString()))
                        }
                        notifyListeners(
                            TerminalEnumEvent.DiscoveredReaders.webEventName,
                            JSObject().put("readers", readersJSObject)
                        )
                        call.resolve(JSObject().put("readers", readersJSObject))
                    }
                },
                object : Callback {
                    override fun onSuccess() {
                        if (discoveryToken === token) {
                            discoveryCancelable = null
                            discoveryToken = null
                        }
                        Log.d(logTag, "Finished discovering readers")
                    }

                    override fun onFailure(e: TerminalException) {
                        if (discoveryToken === token) {
                            discoveryCancelable = null
                            discoveryToken = null
                        }
                        Log.d(logTag, e.localizedMessage)
                    }
                }
            )
    }

    fun connectReader(call: PluginCall) {
        if (this.terminalConnectType == TerminalConnectTypes.TapToPay) {
            this.connectTapToPayReader(call)
        } else if (this.terminalConnectType == TerminalConnectTypes.Internet) {
            this.connectInternetReader(call)
        } else if (this.terminalConnectType == TerminalConnectTypes.Usb) {
            this.connectUsbReader(call)
        } else if (this.terminalConnectType == TerminalConnectTypes.Bluetooth) {
            this.connectBluetoothReader(call)
        } else if (this.terminalConnectType == TerminalConnectTypes.HandOff) {
            this.connectHandOffReader(call)
        } else {
            call.reject("type is not defined.")
        }
    }

    fun getConnectedReader(call: PluginCall) {
        val reader: Reader? = Terminal.getInstance().connectedReader
        if (reader == null) {
            call.resolve(JSObject().put("reader", JSObject.NULL))
        } else {
            call.resolve(JSObject().put("reader", convertReaderInterface(reader)))
        }
    }

    fun disconnectReader(call: PluginCall) {
        if (Terminal.getInstance().connectedReader == null) {
            call.resolve()
            return
        }

        Terminal.getInstance()
            .disconnectReader(
                object : Callback {
                    override fun onSuccess() {
                        notifyListeners(
                            TerminalEnumEvent.DisconnectedReader.webEventName,
                            emptyObject
                        )
                        call.resolve()
                    }

                    override fun onFailure(e: TerminalException) {
                        call.reject(e.localizedMessage, e)
                    }
                }
            )
    }

    private fun connectTapToPayReader(call: PluginCall) {
        val reader = call.getObject("reader")
        val serialNumber = reader.getString("serialNumber")
        this.locationId = call.getString("locationId", this.locationId)

        val foundReader = this.findReader(this.discoveredReadersList, serialNumber)

        if (serialNumber == null || foundReader == null) {
            call.reject("The reader value is not set correctly.")
            return
        }

        val autoReconnectOnUnexpectedDisconnect: Boolean = Objects.requireNonNullElse(
            call.getBoolean("autoReconnectOnUnexpectedDisconnect", false),
            false
        )

        val config: ConnectionConfiguration.TapToPayConnectionConfiguration = ConnectionConfiguration.TapToPayConnectionConfiguration(
            TapUseCase.Pay(this.locationId!!),
            autoReconnectOnUnexpectedDisconnect,
            this.tapToPayReaderListener
        )
        Terminal.getInstance().connectReader(foundReader, config, this.readerCallback(call))
    }

    var tapToPayReaderListener: TapToPayReaderListener = object : TapToPayReaderListener {
        override fun onReaderReconnectFailed(reader: Reader) {
            notifyListeners(
                TerminalEnumEvent.ReaderReconnectFailed.webEventName,
                JSObject().put("reader", convertReaderInterface(reader))
            )
        }

        override fun onReaderReconnectStarted(
            reader: Reader,
            cancelReconnect: Cancelable,
            reason: DisconnectReason
        ) {
            cancelReaderConnectionCancellable = cancelReconnect
            notifyListeners(
                TerminalEnumEvent.ReaderReconnectStarted.webEventName,
                JSObject().put("reason", reason.toString())
                    .put("reader", convertReaderInterface(reader))
            )
        }

        override fun onReaderReconnectSucceeded(reader: Reader) {
            notifyListeners(
                TerminalEnumEvent.ReaderReconnectSucceeded.webEventName,
                JSObject().put("reader", convertReaderInterface(reader))
            )
        }

        override fun onDisconnect(reason: DisconnectReason) {
            notifyListeners(
                TerminalEnumEvent.DisconnectedReader.webEventName,
                JSObject().put("reason", reason.toString())
            )
        }
    }

    var internetReaderListener: InternetReaderListener = object : InternetReaderListener {
        override fun onDisconnect(reason: DisconnectReason) {
            notifyListeners(
                TerminalEnumEvent.DisconnectedReader.webEventName,
                JSObject().put("reason", reason.toString())
            )
        }
    }

    //    ReaderReconnectionListener readerReconnectionListener = new ReaderReconnectionListener() {
    //        @Override
    //        public void onReaderReconnectStarted(@NonNull Reader reader, @NonNull Cancelable cancelable, @NonNull DisconnectReason reason) {
    //            cancelReaderConnectionCancellable = cancelable;
    //            notifyListeners(
    //                TerminalEnumEvent.ReaderReconnectStarted.getWebEventName(),
    //                new JSObject().put("reason", reason.toString()).put("reader", convertReaderInterface(reader))
    //            );
    //        }
    //
    //        @Override
    //        public void onReaderReconnectSucceeded(@NonNull Reader reader) {
    //            notifyListeners(
    //                TerminalEnumEvent.ReaderReconnectSucceeded.getWebEventName(),
    //                new JSObject().put("reader", convertReaderInterface(reader))
    //            );
    //        }
    //
    //        @Override
    //        public void onReaderReconnectFailed(@NonNull Reader reader) {
    //            notifyListeners(
    //                TerminalEnumEvent.ReaderReconnectFailed.getWebEventName(),
    //                new JSObject().put("reader", convertReaderInterface(reader))
    //            );
    //        }
    //    };
    private fun connectInternetReader(call: PluginCall) {
        val reader = call.getObject("reader")
        val serialNumber = reader.getString("serialNumber")
        this.locationId = call.getString("locationId", this.locationId)

        val foundReader = this.findReader(this.discoveredReadersList, serialNumber)

        if (serialNumber == null || foundReader == null) {
            call.reject("The reader value is not set correctly.")
            return
        }

        val config: ConnectionConfiguration.InternetConnectionConfiguration =
            ConnectionConfiguration.InternetConnectionConfiguration(
                this.internetReaderListener,
                true
            )
        Terminal.getInstance().connectReader(foundReader, config, this.readerCallback(call))
    }

    private fun connectUsbReader(call: PluginCall) {
        val reader = call.getObject("reader")
        val serialNumber = reader.getString("serialNumber")
        this.locationId = call.getString("locationId", this.locationId)

        val foundReader = this.findReader(this.discoveredReadersList, serialNumber)

        if (serialNumber == null || foundReader == null) {
            call.reject("The reader value is not set correctly.")
            return
        }

        val config: ConnectionConfiguration.UsbConnectionConfiguration =
            ConnectionConfiguration.UsbConnectionConfiguration(
                this.locationId!!,
                true,
                this.readerListener(),
                testReaderUpdate = if (foundReader.isSimulated) testReaderUpdate else null
            )
        Terminal.getInstance().connectReader(foundReader, config, this.readerCallback(call))
    }

    private fun connectBluetoothReader(call: PluginCall) {
        val reader = call.getObject("reader")
        val serialNumber = reader.getString("serialNumber")
        this.locationId = call.getString("locationId", this.locationId)

        val foundReader = this.findReader(this.discoveredReadersList, serialNumber)

        if (serialNumber == null || foundReader == null) {
            call.reject("The reader value is not set correctly.")
            return
        }
        val autoReconnectOnUnexpectedDisconnect: Boolean = Objects.requireNonNullElse(
            call.getBoolean("autoReconnectOnUnexpectedDisconnect", false),
            false
        )

        val config: ConnectionConfiguration.BluetoothConnectionConfiguration =
            ConnectionConfiguration.BluetoothConnectionConfiguration(
                this.locationId!!,
                autoReconnectOnUnexpectedDisconnect,
                this.readerListener(),
                testReaderUpdate = if (foundReader.isSimulated) testReaderUpdate else null
            )
        Terminal.getInstance().connectReader(foundReader, config, this.readerCallback(call))
    }

    private fun connectHandOffReader(call: PluginCall) {
        val reader = call.getObject("reader")
        val serialNumber = reader.getString("serialNumber")
        val foundReader = this.discoveredReadersList.firstOrNull()

        if (serialNumber == null || foundReader == null) {
            call.reject("The reader value is not set correctly.")
            return
        }

        val config: ConnectionConfiguration.AppsOnDevicesConnectionConfiguration = ConnectionConfiguration.AppsOnDevicesConnectionConfiguration(
            this.handoffReaderListener
        )

        Terminal.getInstance().connectReader(foundReader, config, this.readerCallback(call))
    }

    var handoffReaderListener: AppsOnDevicesListener = object : AppsOnDevicesListener {
        override fun onDisconnect(reason: DisconnectReason) {
            notifyListeners(
                TerminalEnumEvent.DisconnectedReader.webEventName,
                JSObject().put("reason", reason.toString())
            )
        }

        override fun onReportReaderEvent(event: ReaderEvent) {
            notifyListeners(
                TerminalEnumEvent.ReaderEvent.webEventName,
                JSObject().put("event", event.toString())
            )
        }
    }

    fun cancelDiscoverReaders(call: PluginCall) {
        if (discoveryCancelable == null || discoveryCancelable!!.isCompleted) {
            discoveryCancelable = null
            discoveryToken = null
            call.resolve()
            return
        }
        val cancelable = discoveryCancelable!!
        val token = discoveryToken
        cancelable.cancel(
            object : Callback {
                override fun onSuccess() {
                    if (discoveryToken === token) {
                        discoveryCancelable = null
                        discoveryToken = null
                    }
                    notifyListeners(
                        TerminalEnumEvent.CancelDiscoveredReaders.webEventName,
                        emptyObject
                    )
                    call.resolve()
                }

                override fun onFailure(e: TerminalException) {
                    call.reject(e.localizedMessage, e)
                }
            }
        )
    }

    fun collectPaymentMethod(call: PluginCall) {
        val paymentIntent = call.getString("paymentIntent")
        if (paymentIntent == null) {
            call.reject("The value of paymentIntent is not set correctly.")
            return
        }
        this.collectCall = call
        Terminal.getInstance().retrievePaymentIntent(paymentIntent, createPaymentIntentCallback)
    }

    fun cancelCollectPaymentMethod(call: PluginCall) {
        if (this.collectCancelable == null || collectCancelable!!.isCompleted) {
            call.resolve()
            return
        }

        collectCancelable!!.cancel(
            object : Callback {
                override fun onSuccess() {
                    notifyListeners(TerminalEnumEvent.Canceled.webEventName, emptyObject)
                    call.resolve()
                }

                override fun onFailure(e: TerminalException) {
                    call.reject(e.localizedMessage)
                }
            }
        )
    }

    private val createPaymentIntentCallback: PaymentIntentCallback =
        object : PaymentIntentCallback {
            override fun onSuccess(paymentIntent: PaymentIntent) {
                val collectConfig: CollectPaymentIntentConfiguration =
                    CollectPaymentIntentConfiguration.Builder().updatePaymentIntent(true).build()
                collectCancelable = Terminal.getInstance().collectPaymentMethod(
                    paymentIntent,
                    collectPaymentMethodCallback,
                    collectConfig
                )
            }

            override fun onFailure(exception: TerminalException) {
                notifyListeners(TerminalEnumEvent.Failed.webEventName, emptyObject)
                val returnObject = JSObject()
                returnObject.put("message", exception.localizedMessage)
                if (exception.apiError != null) {
                    returnObject.put("code", exception.apiError!!.code)
                    returnObject.put("declineCode", exception.apiError!!.declineCode)
                }
                collectCall!!.reject(exception.localizedMessage, null as String?, returnObject)
            }
        }

    private val collectPaymentMethodCallback: PaymentIntentCallback =
        object : PaymentIntentCallback {
            override fun onSuccess(paymentIntent: PaymentIntent) {
                paymentIntentInstance = paymentIntent
                notifyListeners(TerminalEnumEvent.CollectedPaymentIntent.webEventName, emptyObject)

                val pm = paymentIntent.paymentMethod
                val card = pm?.cardPresentDetails ?: pm?.interacPresentDetails
                val chargeDetails = paymentIntent.latestCharge
                    ?.takeIf { pm?.id != null && it.paymentMethodId == pm.id }
                    ?.paymentMethodDetails
                val chargeCard = chargeDetails?.cardPresentDetails ?: chargeDetails?.interacPresentDetails
                if (card != null) {
                    collectCall!!.resolve(
                        JSObject()
                            .put("brand", card.brand)
                            .put("cardholderName", card.cardholderName)
                            .put("country", card.country)
                            .put("expMonth", card.expMonth)
                            .put("expYear", card.expYear)
                            .put("funding", card.funding)
                            .put("last4", card.last4)
                            .put("emvAuthData", chargeCard?.emvAuthData)
                            .put("generatedCard", chargeCard?.generatedCard)
                            .put("incrementalAuthorizationStatus", chargeCard?.incrementalAuthorizationStatus)
                            .put("networks", card.networks)
                            .put("readMethod", card.readMethod)
                    )
                } else {
                    collectCall!!.resolve()
                }
            }

            override fun onFailure(e: TerminalException) {
                notifyListeners(TerminalEnumEvent.Failed.webEventName, emptyObject)
                var errorCode: String? = "generic_error"
                if (e.apiError != null && e.apiError!!.code != null) {
                    errorCode = e.apiError!!.code
                }
                val returnObject = JSObject()
                returnObject.put("message", e.localizedMessage)
                if (e.apiError != null) {
                    returnObject.put("code", e.apiError!!.code)
                    returnObject.put("declineCode", e.apiError!!.declineCode)
                }
                collectCall!!.reject(e.localizedMessage, errorCode, returnObject)
            }
        }

    fun confirmPaymentIntent(call: PluginCall) {
        if (this.paymentIntentInstance == null) {
            call.reject("PaymentIntent not found for confirmPaymentIntent. Use collect method first and try again.")
            return
        }

        this.confirmPaymentIntentCall = call
        Terminal.getInstance()
            .confirmPaymentIntent(this.paymentIntentInstance!!, confirmPaymentMethodCallback)
    }

    fun installAvailableUpdate(call: PluginCall) {
        Terminal.getInstance().installAvailableUpdate()
        call.resolve(emptyObject)
    }

    fun cancelInstallUpdate(call: PluginCall) {
        if (this.installUpdateCancelable == null || installUpdateCancelable!!.isCompleted) {
            call.resolve()
            return
        }

        installUpdateCancelable!!.cancel(
            object : Callback {
                override fun onSuccess() {
                    call.resolve()
                }

                override fun onFailure(e: TerminalException) {
                    call.reject(e.localizedMessage)
                }
            }
        )
    }

    fun setReaderDisplay(call: PluginCall) {
        val currency = call.getString("currency", null)
        if (currency == null) {
            call.reject("You must provide a currency value")
            return
        }

        val tax: Int = call.getInt("tax", 0)!!
        val total: Int = call.getInt("total", 0)!!
        if (total == 0) {
            call.reject("You must provide a total value")
            return
        }

        val lineItems = call.getArray("lineItems")
        val lineItemsList: List<JSONObject>
        try {
            lineItemsList = lineItems.toList()
        } catch (e: JSONException) {
            call.reject(e.localizedMessage)
            return
        }

        val cartLineItems: MutableList<CartLineItem> = ArrayList()
        for (item in lineItemsList) {
            try {
                val itemObj = JSObject.fromJSONObject(item)
                cartLineItems.add(
                    CartLineItem.Builder(
                        Objects.requireNonNull(itemObj.getString("displayName")!!),
                        Objects.requireNonNull(itemObj.getInteger("quantity")!!),
                        Objects.requireNonNull(itemObj.getInteger("amount")!!).toLong()
                    ).build()
                )
            } catch (e: JSONException) {
                call.reject(e.localizedMessage)
                return
            }
        }

        val cart: Cart = Cart.Builder(currency, tax.toLong(), total.toLong(), cartLineItems).build()

        Terminal.getInstance()
            .setReaderDisplay(
                cart,
                object : Callback {
                    override fun onSuccess() {
                        call.resolve()
                    }

                    override fun onFailure(e: TerminalException) {
                        call.reject(e.errorMessage)
                    }
                }
            )
    }

    fun clearReaderDisplay(call: PluginCall) {
        Terminal.getInstance()
            .clearReaderDisplay(
                object : Callback {
                    override fun onSuccess() {
                        call.resolve()
                    }

                    override fun onFailure(e: TerminalException) {
                        call.reject(e.errorMessage)
                    }
                }
            )
    }

    fun rebootReader(call: PluginCall) {
        Terminal.getInstance()
            .rebootReader(
                object : Callback {
                    override fun onSuccess() {
                        paymentIntentInstance = null
                        call.resolve(emptyObject)
                    }

                    override fun onFailure(e: TerminalException) {
                        call.reject(e.localizedMessage)
                    }
                }
            )
    }

    fun cancelReaderReconnection(call: PluginCall) {
        if (cancelReaderConnectionCancellable == null || cancelReaderConnectionCancellable!!.isCompleted) {
            call.resolve()
            return
        }
        cancelReaderConnectionCancellable!!.cancel(
            object : Callback {
                override fun onSuccess() {
                    call.resolve()
                }

                override fun onFailure(e: TerminalException) {
                    call.reject(e.localizedMessage, e)
                }
            }
        )
    }

    private val confirmPaymentMethodCallback: PaymentIntentCallback =
        object : PaymentIntentCallback {
            override fun onSuccess(paymentIntent: PaymentIntent) {
                notifyListeners(TerminalEnumEvent.ConfirmedPaymentIntent.webEventName, emptyObject)
                paymentIntentInstance = null
                confirmPaymentIntentCall!!.resolve()
            }

            override fun onFailure(e: TerminalException) {
                notifyListeners(TerminalEnumEvent.Failed.webEventName, emptyObject)
                val returnObject = JSObject()
                returnObject.put("message", e.localizedMessage)
                if (e.apiError != null) {
                    returnObject.put("code", e.apiError!!.code)
                    returnObject.put("declineCode", e.apiError!!.declineCode)
                }
                confirmPaymentIntentCall!!.reject(
                    e.localizedMessage,
                    null as String?,
                    returnObject
                )
            }
        }

    init {
        this.contextSupplier = contextSupplier
        this.discoveredReadersList = ArrayList()
    }

    private fun readerCallback(call: PluginCall): ReaderCallback {
        return object : ReaderCallback {
            override fun onSuccess(reader: Reader) {
                notifyListeners(TerminalEnumEvent.ConnectedReader.webEventName, emptyObject)
                call.resolve()
            }

            override fun onFailure(e: TerminalException) {
                e.printStackTrace()
                call.reject(e.localizedMessage, e)
            }
        }
    }

    private fun readerListener(): MobileReaderListener {
        return object : MobileReaderListener {
            override fun onStartInstallingUpdate(
                update: ReaderSoftwareUpdate,
                cancelable: Cancelable?
            ) {
                // Show UI communicating that a required update has started installing
                installUpdateCancelable = cancelable
                notifyListeners(
                    TerminalEnumEvent.StartInstallingUpdate.webEventName,
                    JSObject().put("update", convertReaderSoftwareUpdate(update))
                )
            }

            override fun onReportReaderSoftwareUpdateProgress(progress: Float) {
                // Update the progress of the install
                notifyListeners(
                    TerminalEnumEvent.ReaderSoftwareUpdateProgress.webEventName,
                    JSObject().put("progress", progress.toDouble())
                )
            }

            override fun onFinishInstallingUpdate(
                update: ReaderSoftwareUpdate?,
                e: TerminalException?
            ) {
                val eventObject = JSObject()

                if (e != null) {
                    // note: Since errorCode cannot be obtained in iOS, use errorMessage for unification.
                    eventObject.put("error", e.localizedMessage)
                    notifyListeners(
                        TerminalEnumEvent.FinishInstallingUpdate.webEventName,
                        eventObject
                    )
                    return
                }

                eventObject.put(
                    "update",
                    if (update == null) null else convertReaderSoftwareUpdate(update)
                )
                notifyListeners(TerminalEnumEvent.FinishInstallingUpdate.webEventName, eventObject)
            }

            override fun onBatteryLevelUpdate(
                batteryLevel: Float,
                batteryStatus: BatteryStatus,
                isCharging: Boolean
            ) {
                notifyListeners(
                    TerminalEnumEvent.BatteryLevel.webEventName,
                    JSObject().put("level", batteryLevel.toDouble()).put("charging", isCharging)
                        .put("status", batteryStatus.toString())
                )
            }

            override fun onReportLowBatteryWarning() {}

            override fun onReportAvailableUpdate(update: ReaderSoftwareUpdate) {
                // An update is available for the connected reader. Show this update in your application.
                // This update can be installed using `Terminal.getInstance().installAvailableUpdate`.
                notifyListeners(
                    TerminalEnumEvent.ReportAvailableUpdate.webEventName,
                    JSObject().put("update", convertReaderSoftwareUpdate(update))
                )
            }

            override fun onReportReaderEvent(event: ReaderEvent) {
                notifyListeners(
                    TerminalEnumEvent.ReaderEvent.webEventName,
                    JSObject().put("event", event.toString())
                )
            }

            override fun onRequestReaderDisplayMessage(message: ReaderDisplayMessage) {
                notifyListeners(
                    TerminalEnumEvent.RequestDisplayMessage.webEventName,
                    JSObject().put("messageType", message.name).put("message", message.toString())
                )
            }

            override fun onRequestReaderInput(options: ReaderInputOptions) {
                val optionsList: List<ReaderInputOptions.ReaderInputOption> = options.options
                val jsOptions = JSArray()
                for (optionType in optionsList) {
                    jsOptions.put(optionType.name)
                }

                notifyListeners(
                    TerminalEnumEvent.RequestReaderInput.webEventName,
                    JSObject().put("options", jsOptions).put("message", options.toString())
                )
            }

            override fun onDisconnect(reason: DisconnectReason) {
                notifyListeners(
                    TerminalEnumEvent.DisconnectedReader.webEventName,
                    JSObject().put("reason", reason.toString())
                )
            }
        }
    }

    fun setTapToPayUxConfiguration(call: PluginCall) {
        try {
            val builder = TapToPayUxConfiguration.Builder()

            // Parse colors
            call.getObject("colors")?.let { colorsObj ->
                val colorSchemeBuilder = TapToPayUxConfiguration.ColorScheme.Builder()
                colorsObj.getString("primary")?.let { colorSchemeBuilder.primary(parseColor(it)) }
                colorsObj.getString("success")?.let { colorSchemeBuilder.success(parseColor(it)) }
                colorsObj.getString("error")?.let { colorSchemeBuilder.error(parseColor(it)) }
                builder.colorScheme(colorSchemeBuilder.build())
            }

            // Parse dark mode
            call.getString("darkMode")?.let { darkModeStr ->
                val darkMode = when (darkModeStr) {
                    "DARK" -> TapToPayUxConfiguration.Theme.DARK
                    "LIGHT" -> TapToPayUxConfiguration.Theme.LIGHT
                    else -> TapToPayUxConfiguration.Theme.SYSTEM
                }
                builder.theme(darkMode)
            }

            // TODO: Tap zone support requires Stripe Terminal SDK v5+
            // Uncomment when upgrading from v4.7 to v5+
            // call.getObject("tapZone")?.let { tapZoneObj ->
            //     val tapZone = when (tapZoneObj.getString("type")) {
            //         "front" -> TapToPayUxConfiguration.TapZone.Front(
            //             tapZoneObj.getDouble("xBias")?.toFloat() ?: 0.5f,
            //             tapZoneObj.getDouble("yBias")?.toFloat() ?: 0.5f
            //         )
            //         "behind" -> TapToPayUxConfiguration.TapZone.Behind(
            //             tapZoneObj.getDouble("xBias")?.toFloat() ?: 0.5f,
            //             tapZoneObj.getDouble("yBias")?.toFloat() ?: 0.5f
            //         )
            //         "above" -> TapToPayUxConfiguration.TapZone.Above(
            //             tapZoneObj.getDouble("bias")?.toFloat() ?: 0.5f
            //         )
            //         "below" -> TapToPayUxConfiguration.TapZone.Below(
            //             tapZoneObj.getDouble("bias")?.toFloat() ?: 0.5f
            //         )
            //         "left" -> TapToPayUxConfiguration.TapZone.Left(
            //             tapZoneObj.getDouble("bias")?.toFloat() ?: 0.5f
            //         )
            //         "right" -> TapToPayUxConfiguration.TapZone.Right(
            //             tapZoneObj.getDouble("bias")?.toFloat() ?: 0.5f
            //         )
            //         else -> TapToPayUxConfiguration.TapZone.Default
            //     }
            //     builder.tapZone(tapZone)
            // }

            Terminal.getInstance().setTapToPayUxConfiguration(builder.build())
            call.resolve()
        } catch (ex: Exception) {
            call.reject(ex.message)
        }
    }

    private fun parseColor(colorStr: String): TapToPayUxConfiguration.Color {
        return if (colorStr == "default") {
            TapToPayUxConfiguration.Color.Default
        } else {
            TapToPayUxConfiguration.Color.Value(Color.parseColor(colorStr))
        }
    }

    private fun convertReaderInterface(reader: Reader?): JSObject {
        return JSObject()
            .put("label", reader!!.label)
            .put("serialNumber", reader.serialNumber)
            .put("id", reader.id)
            .put("locationId", if (reader.location != null) reader.location!!.id else null)
            .put("deviceSoftwareVersion", reader.softwareVersion)
            .put("simulated", reader.isSimulated)
            .put("serialNumber", reader.serialNumber)
            .put("ipAddress", reader.ipAddress)
            .put("baseUrl", reader.baseUrl)
            .put("bootloaderVersion", reader.bootloaderVersion)
            .put("configVersion", reader.configVersion)
            .put("emvKeyProfileId", reader.emvKeyProfileId)
            .put("firmwareVersion", reader.firmwareVersion)
            .put("hardwareVersion", reader.hardwareVersion)
            .put("macKeyProfileId", reader.macKeyProfileId)
            .put("pinKeyProfileId", reader.pinKeyProfileId)
            .put("trackKeyProfileId", reader.trackKeyProfileId)
            .put("settingsVersion", reader.settingsVersion)
            .put("pinKeysetId", reader.pinKeysetId)
            .put("deviceType", terminalMappers.mapFromDeviceType(reader.deviceType))
            .put("status", terminalMappers.mapFromNetworkStatus(reader.networkStatus))
            .put("locationStatus", terminalMappers.mapFromLocationStatus(reader.locationStatus))
            .put(
                "batteryLevel",
                if (reader.batteryLevel != null) reader.batteryLevel!!.toDouble() else null
            )
            .put(
                "availableUpdate",
                terminalMappers.mapFromReaderSoftwareUpdate(reader.availableUpdate)
            )
            .put("location", terminalMappers.mapFromLocation(reader.location))
    }

    private fun convertReaderSoftwareUpdate(update: ReaderSoftwareUpdate): JSObject? {
        return terminalMappers.mapFromReaderSoftwareUpdate(update)
    }

    private fun findReader(discoveredReadersList: List<Reader?>, serialNumber: String?): Reader? {
        var foundReader: Reader? = null
        foundReader = discoveredReadersList
            .stream()
            .filter { device: Reader? -> serialNumber != null && serialNumber == device!!.serialNumber }
            .findFirst()
            .orElse(null)

        return foundReader
    }
}
