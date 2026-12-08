package ru.colpak.share;

import java.util.Locale;

/** Curated package namespaces, not a country-of-origin detector. */
final class RussianApps {
    private static final String[] NAMESPACES={
        // Banks, finance and payments
        "ru.sberbankmobile","ru.sberbank","com.sberbank","com.idamob.tinkoff.android","ru.tinkoff","ru.tbank",
        "ru.vtb24.mobilebanking.android","ru.vtb","ru.alfabank","ru.alfabank.mobile.android","com.alfabank",
        "ru.gazprombank.android.mobilebank","ru.gazprombank","ru.raiffeisen","ru.rosbank","ru.psbank","ru.psb",
        "ru.rshb","ru.openbank","ru.sovcombank","ru.halva","ru.akbars","ru.mkb","ru.ubrr","ru.mtsbank",
        "ru.otpbank","ru.pochtabank","ru.zenit","ru.bspb","ru.uralsib","ru.rencredit","ru.rncb",
        "ru.domrf","ru.finam","com.bcs","ru.bcs","ru.yoomoney","ru.yoo.money","ru.yandex.money","ru.nspk","ru.mirpay",
        // Communication, social, media and search
        "com.vkontakte.android","com.vk","ru.vk","ru.ok.android","ru.ok","ru.mail","com.mail",
        "ru.oneme.app","ru.max","com.icq","ru.yandex","com.yandex","com.yandex.browser","ru.dzen","ru.rutube",
        "com.rutube","ru.ivi","ru.okko","ru.wink","ru.start","ru.premier","ru.kion","ru.kinopoisk",
        "ru.zvuk","com.zvuk","ru.litres","ru.bookmate","ru.2gis","com.doublegis","ru.avito",
        // Shopping, delivery, transport, telecom, government
        "ru.ozon","com.ozon","com.wildberries.ru","ru.wildberries","com.wildberries",
        "ru.market","ru.lamoda","com.lamoda","ru.sportmaster","ru.mvideo","ru.eldorado","ru.dns",
        "ru.x5","ru.perekrestok","ru.pyaterochka","ru.magnit","ru.lenta","ru.vkusvill","ru.samokat",
        "ru.sbermarket","ru.kuper","ru.sbermegamarket","ru.megamarket","ru.deliveryclub","ru.dostavista",
        "ru.dodopizza","com.dodopizza","ru.gulliver","ru.rzd","ru.aeroflot","ru.s7","ru.utu",
        "ru.tutu","ru.ostrovok","ru.citymobil","ru.taxsee","ru.mosmetro","ru.mos","ru.mosreg",
        "ru.gosuslugi","ru.rt","ru.rostelecom","ru.mts","ru.megafon","ru.beeline","ru.tele2",
        "com.yota","ru.yota","ru.rustore","ru.vk.store","ru.russianpost","com.octopod.russianpost",
        "ru.nalog","ru.fns","ru.sfr","ru.rosreestr","ru.rosatom",
        "ru.hh","ru.superjob","ru.profi","ru.youla","ru.cian","ru.domclick","ru.flamp","ru.kaspersky",
        "com.kaspersky","ru.drweb","com.drweb","ru.letai","ru.uralairlines","ru.sravni","ru.banki"
    };
    static boolean matches(String pkg){
        if(pkg==null)return false;
        String p=pkg.toLowerCase(Locale.ROOT);
        for(String s:NAMESPACES)if(p.equals(s)||p.startsWith(s+"."))return true;
        return false;
    }
}
