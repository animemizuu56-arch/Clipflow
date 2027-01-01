package com.affm.clipflow

import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import org.json.JSONObject

/**
 * Server AI ClipFlow. Sengaja satu domain dengan unduhan pembaruan (Supabase), lalu diteruskan
 * ke Cloudflare di sisi server, karena sebagian jaringan tidak bisa membuka Cloudflare Workers.
 */
object Cloud {
    private const val ADDRESS = "https://ywntfkkkghdzkgzpswch.supabase.co/functions/v1/tanya"

    fun post(path: String, body: ByteArray, type: String): JSONObject {
        val c = URL(ADDRESS + path).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 20_000
            c.readTimeout = 75_000
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", type)
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
            val code = c.responseCode
            val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            return runCatching { JSONObject(text) }.getOrElse { JSONObject().put("error", "Server menjawab dengan kode $code. Coba lagi nanti.") }
        } finally {
            c.disconnect()
        }
    }

    /** Pesan yang menyebut penyebabnya, supaya gangguan bisa dilaporkan dengan jelas. */
    fun explain(error: Throwable?) = when (error) {
        is UnknownHostException -> "Server tidak ditemukan. Periksa internet atau coba jaringan lain."
        is SocketTimeoutException -> "Server terlalu lama menjawab. Coba lagi."
        else -> "Tidak bisa tersambung (${error?.javaClass?.simpleName ?: "tidak diketahui"}). Coba lagi."
    }
}
