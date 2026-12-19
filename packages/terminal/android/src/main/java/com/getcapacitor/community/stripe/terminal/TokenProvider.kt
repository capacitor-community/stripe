package com.getcapacitor.community.stripe.terminal

import android.content.Context
import com.android.volley.Request
import com.android.volley.Response
import com.android.volley.VolleyError
import com.android.volley.toolbox.StringRequest
import com.android.volley.toolbox.Volley
import com.getcapacitor.JSObject
import com.getcapacitor.PluginCall
import com.getcapacitor.community.stripe.terminal.models.EventNotifier
import com.stripe.stripeterminal.external.callable.ConnectionTokenCallback
import com.stripe.stripeterminal.external.callable.ConnectionTokenProvider
import com.stripe.stripeterminal.external.models.ConnectionTokenException
import org.json.JSONException
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.util.ArrayDeque

// Terminal retains one provider for the process, even when Capacitor recreates the plugin.
internal object TokenProvider : ConnectionTokenProvider {
    private data class Binding(
        val applicationContext: Context,
        val endpoint: String,
        val events: WeakReference<EventNotifier>
    )

    @Volatile private lateinit var binding: Binding
    private val queue by lazy { Volley.newRequestQueue(binding.applicationContext) }
    private val pending = ArrayDeque<ConnectionTokenCallback>()

    fun bind(context: Context, endpoint: String, events: EventNotifier) {
        val previous = synchronized(this) {
            val changedOwner = ::binding.isInitialized && binding.events.get() !== events
            binding = Binding(context.applicationContext, endpoint, WeakReference(events))
            if (changedOwner) pending.toList().also { pending.clear() } else emptyList()
        }
        // Do not invoke SDK callbacks while holding the provider lock.
        previous.forEach {
            it.onFailure(ConnectionTokenException("Stripe Terminal plugin was replaced"))
        }
    }

    fun setConnectionToken(call: PluginCall, events: EventNotifier) {
        val callback = synchronized(this) {
            if (::binding.isInitialized && binding.events.get() === events) pending.poll() else null
        }
        if (callback == null) {
            call.reject("Stripe Terminal do not pending fetchConnectionToken")
            return
        }
        val token = call.getString("token", "")
        if (token.isNullOrBlank()) {
            callback.onFailure(ConnectionTokenException("Missing `token` is empty"))
            call.reject("Missing `token` is empty")
        } else {
            callback.onSuccess(token)
            call.resolve()
        }
    }

    override fun fetchConnectionToken(callback: ConnectionTokenCallback) {
        val endpoint: String
        val events: EventNotifier?
        synchronized(this) {
            endpoint = binding.endpoint
            events = binding.events.get()
            if (endpoint.isEmpty() && events != null) pending.add(callback)
        }
        if (endpoint.isEmpty()) {
            if (events == null) {
                callback.onFailure(ConnectionTokenException("Stripe Terminal plugin is unavailable"))
                return
            }
            events.accept(TerminalEnumEvent.RequestedConnectionToken.webEventName, JSObject())
            return
        }

        try {
            val response = TokenResponse(callback)
            val request = StringRequest(Request.Method.POST, endpoint, response, response)
            request.setShouldCache(false)
            queue.add(request)
        } catch (e: Exception) {
            callback.onFailure(ConnectionTokenException("Failed to fetch connection token", e))
        }
    }
}

internal class TokenResponse(private val callback: ConnectionTokenCallback) :
    Response.Listener<String>, Response.ErrorListener {
    override fun onResponse(response: String) {
        val secret = try {
            JSONObject(response).opt("secret") as? String
        } catch (_: JSONException) {
            // Android JSON exceptions may contain the raw response.
            null
        }
        if (secret.isNullOrBlank()) {
            callback.onFailure(ConnectionTokenException("Invalid connection token response"))
        } else {
            callback.onSuccess(secret)
        }
    }

    override fun onErrorResponse(error: VolleyError) {
        callback.onFailure(ConnectionTokenException("Failed to fetch connection token", error))
    }
}
