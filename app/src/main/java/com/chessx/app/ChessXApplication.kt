package com.chessx.app

import android.app.Application
import com.chessx.app.data.ChessXController

class ChessXApplication : Application() {
    lateinit var controller: ChessXController
        private set

    override fun onCreate() {
        super.onCreate()
        controller = ChessXController(this)
    }
}
