package com.example.util

import android.content.Context
import com.example.model.SearchEngineOption
import com.example.model.YouTubeUtils
import java.net.URLEncoder

object WebSearchUtils {
    fun buildGoogleImagesUrl(query: String): String {
        val clean = query.trim().ifBlank { "reference photography" }
        val encoded = URLEncoder.encode(clean, "UTF-8")
        return "https://www.google.com/search?tbm=isch&q=$encoded"
    }

    fun buildFactCheckUrl(
        query: String,
        engine: SearchEngineOption = SearchEngineOption.GOOGLE
    ): String {
        val clean = query.trim().ifBlank { "fact check" }
        val encoded = URLEncoder.encode(clean, "UTF-8")
        return when (engine) {
            SearchEngineOption.GOOGLE -> "https://www.google.com/search?q=$encoded"
            SearchEngineOption.DUCKDUCKGO -> "https://duckduckgo.com/?q=$encoded"
            SearchEngineOption.WIKIPEDIA -> "https://en.wikipedia.org/wiki/Special:Search?search=$encoded"
        }
    }

    fun openGoogleImages(context: Context, query: String): Boolean {
        return YouTubeUtils.openExternalUrl(context, buildGoogleImagesUrl(query))
    }

    fun openFactCheck(
        context: Context,
        query: String,
        engine: SearchEngineOption = SearchEngineOption.GOOGLE
    ): Boolean {
        return YouTubeUtils.openExternalUrl(context, buildFactCheckUrl(query, engine))
    }
}
