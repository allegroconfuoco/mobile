package com.callmetrinity.fuoco

import android.app.Application

class FuocoApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
