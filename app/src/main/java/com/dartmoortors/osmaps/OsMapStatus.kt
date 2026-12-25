package com.dartmoortors.osmaps

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** Whether OS tiles are loading, and when the map should ask for them again. */
class OsMapStatus {
    private val _problem = MutableStateFlow<OsTileProblem?>(null)
    val problem: StateFlow<OsTileProblem?> = _problem

    /** Goes up each time the map should reload its tiles. */
    private val _reloads = MutableStateFlow(0)
    val reloads: StateFlow<Int> = _reloads

    fun tileFinished(problem: OsTileProblem?) {
        _problem.value = problem
    }

    fun retry() {
        _problem.value = null
        _reloads.update { it + 1 }
    }

    fun connectionReturned() {
        if (_problem.value == OsTileProblem.OFFLINE) retry()
    }
}
