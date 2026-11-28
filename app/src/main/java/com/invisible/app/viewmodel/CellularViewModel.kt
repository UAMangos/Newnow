package com.invisible.app.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import com.invisible.app.data.system.CellularManager

class CellularViewModel : ViewModel() {

    private var _cellularManager: CellularManager? = null
    private val cellularManager: CellularManager
        get() = _cellularManager ?: throw IllegalStateException("Context not set")

    fun init(context: Context) {
        _cellularManager = CellularManager.getInstance(context.applicationContext)
    }

    fun getOperatorName(): String = cellularManager.getOperatorName()

    fun estimateDistanceFromSignal(dbm: Int): Double = CellularManager.estimateDistanceFromSignal(dbm)
}
