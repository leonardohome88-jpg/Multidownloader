package com.cyberconexion.multidownloader

import java.util.Locale

object Util {
    fun esEnlace(t: String) = t.startsWith("http://", true) || t.startsWith("https://", true)

    fun tamano(bytes: Double): String {
        var b = bytes
        val u = arrayOf("B", "KB", "MB", "GB")
        var i = 0
        while (b >= 1024 && i < u.size - 1) { b /= 1024; i++ }
        return if (i == 0) String.format(Locale.US, "%.0f %s", b, u[i]) else String.format(Locale.US, "%.1f %s", b, u[i])
    }

    /** "2.10MiB/s" o "9.12MiB" → bytes */
    fun aBytes(s: String): Double {
        val m = Regex("""([\d.]+)\s*([KMGT]?)i?B""").find(s) ?: return 0.0
        val v = m.groupValues[1].toDoubleOrNull() ?: return 0.0
        return when (m.groupValues[2]) {
            "K" -> v * 1024; "M" -> v * 1024 * 1024; "G" -> v * 1024 * 1024 * 1024
            "T" -> v * Math.pow(1024.0, 4.0); else -> v
        }
    }

    fun duracion(seg: Double): String {
        val t = Math.round(seg)
        val h = t / 3600; val m = (t % 3600) / 60; val s = t % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
    }

    fun vistas(n: Double): String = when {
        n >= 1e9 -> String.format(Locale.US, "%.1f mil M de vistas", n / 1e9)
        n >= 1e6 -> String.format(Locale.US, "%.1f M de vistas", n / 1e6)
        n >= 1e3 -> String.format(Locale.US, "%.1f mil vistas", n / 1e3)
        else -> String.format(Locale.US, "%.0f vistas", n)
    }.replace(".0 ", " ")

    fun nombreResolucion(h: Int) = when {
        h >= 4320 -> " (8K)"; h >= 2160 -> " (4K)"; h >= 1440 -> " (2K)"
        h >= 1080 -> " (Full HD)"; h >= 720 -> " (HD)"; else -> ""
    }

    fun limpiarNombre(n: String): String =
        n.replace(Regex("""[\\/:*?"<>|]"""), "").trim().trimEnd('.')

    fun esBloqueoBot(e: String?) = e != null &&
        (e.contains("not a bot", true) || (e.contains("confirm you", true) && !e.contains("age", true)))

    fun traducirError(e: String): String {
        val x = e.lowercase()
        return when {
            esBloqueoBot(e) -> "YouTube pidió verificar que no eres un robot. Inicia sesión en YouTube en Ajustes o espera un rato"
            "unsupported url" in x -> "ese enlace no es compatible"
            "private video" in x -> "el video es privado"
            "sign in to confirm your age" in x || "age-restricted" in x -> "el video pide confirmar la edad (inicia sesión en Ajustes)"
            "video unavailable" in x || "not available" in x -> "el video no está disponible"
            "login required" in x || "log in" in x -> "este video pide iniciar sesión"
            "http error 403" in x -> "acceso bloqueado (403); actualiza yt-dlp en Ajustes"
            "requested format is not available" in x -> "no hay esa calidad para este video; prueba otra"
            "unable to download" in x || "timed out" in x || "getaddrinfo" in x || "network is unreachable" in x -> "problema de conexión a internet"
            "no space left" in x -> "no hay espacio en el teléfono"
            else -> e.take(220)
        }
    }

    fun nombreSitio(s: String) = when (s.lowercase()) {
        "youtube", "youtubetab" -> "YouTube"; "tiktok" -> "TikTok"; "facebook" -> "Facebook"
        "instagram" -> "Instagram"; "soundcloud" -> "SoundCloud"; "twitter" -> "X (Twitter)"
        "vimeo" -> "Vimeo"; "" -> "Video"; else -> s
    }
}
