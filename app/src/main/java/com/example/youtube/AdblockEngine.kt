package com.example.youtube

object AdblockEngine {
    init {
        System.loadLibrary("adblock_jni")
    }

    external fun initEngine(rules: String)
    external fun shouldBlock(url: String, sourceUrl: String, requestType: String): Boolean
}