package com.jyotiska.t300control

import android.app.Application
import com.jyotiska.t300control.data.T300Repository

class T300Application : Application() {
    lateinit var repository: T300Repository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = T300Repository(applicationContext)
    }
}
