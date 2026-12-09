package com.example.presentation.navigation

import kotlinx.serialization.Serializable

@Serializable
object DashboardRoute

@Serializable
object MarketsRoute

@Serializable
data class SymbolDetailRoute(val symbol: String)

@Serializable
object BacktestRoute

@Serializable
object SimulationHistoryRoute

@Serializable
object SystemHubRoute
