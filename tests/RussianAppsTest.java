package ru.colpak.share;
public final class RussianAppsTest {
    public static void main(String[] args){
        for(String pkg:new String[]{"ru.sberbankmobile","com.idamob.tinkoff.android","ru.vtb24.mobilebanking.android","com.vkontakte.android","ru.yandex.searchplugin","ru.oneme.app","ru.ozon.app.android","ru.gosuslugi"})
            if(!RussianApps.matches(pkg))throw new AssertionError(pkg);
        for(String pkg:new String[]{"org.telegram.messenger","com.whatsapp","com.google.android.youtube","ru.colpak.share.root","ru.yandexevil","ru.unknown"})
            if(RussianApps.matches(pkg))throw new AssertionError(pkg);
    }
}
