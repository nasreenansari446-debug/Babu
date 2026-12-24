package com.espos.communication

interface EspTransport {
    val isConnected: Boolean
    fun connect(onLine: (String) -> Unit, onDisconnected: (String) -> Unit)
    fun sendRaw(frame: String)
    fun disconnect()
}
