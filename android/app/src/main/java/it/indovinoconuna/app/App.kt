package it.indovinoconuna.app

import android.app.Application

class App : Application() {
    val graph: AppGraph by lazy { DefaultAppGraph(this) }
}
