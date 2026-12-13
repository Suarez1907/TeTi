package com.teti.iptv.player

/**
 * Oynatıcı ekranı açık ve oynuyorken (ve kullanıcı Pro ise) true. Etkinlik, kullanıcı uygulamadan
 * ayrılırken (Ana Ekran tuşu) bu değere bakıp resim içinde resme geçer.
 */
object PipState {
    @Volatile
    var enabled: Boolean = false
}
