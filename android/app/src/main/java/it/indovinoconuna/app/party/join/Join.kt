package it.indovinoconuna.app.party.join

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Partite in attesa sulla stessa rete: un tocco e [onPick] riceve il codice. Non mostra nulla se non ce ne sono. */
@Composable
fun NearbyGames(onPick: (code: String) -> Unit, modifier: Modifier = Modifier) = Unit

/** «Inquadra il QR»: [onCode] riceve il codice della stanza. Non mostra nulla dove non si può scansionare (TV compresa). */
@Composable
fun ScanQrButton(onCode: (code: String) -> Unit, modifier: Modifier = Modifier) = Unit

/** Annuncia la stanza sulla rete locale finché [code] non è null e la schermata è visibile. */
@Composable
fun AdvertiseGame(code: String?) = Unit
