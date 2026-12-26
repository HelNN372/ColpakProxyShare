package ru.colpak.share;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.net.*;
import java.security.SecureRandom;
import java.util.*;

public class MainActivity extends Activity {
    private ShizukuNetwork shizukuNetwork;
    private TextView rootShareInfo,deviceSummary;
    private LinearLayout deviceRows, inlineServers;
    private TextView geoFilesStatus;
    private final Map<String,Boolean> collapsedSections=new HashMap<>();
    private String deviceSignature="";
    private long deviceRefreshUntil,deviceRefreshRevision;
    private static final int BG=0xff101119, CARD=0xff1D1D28, INK=0xffFFF9EF, MUTED=0xffB2B1C1, ACCENT=0xffFFC178;
    private final ArrayList<LinearLayout> pages=new ArrayList<>();
    private final ArrayList<NavigationItem> navigation=new ArrayList<>();
    private SwipeScrollView pageScroll;
    private final ArrayList<DisclosureView> disclosures=new ArrayList<>();
    private LinearLayout rootControls;
    private TextView pageTitle,connectionSubtitle,telegramQuick;
    private LinearLayout credentials;
    private AmbientView ambient;
    private AnimatedNavigation bottomNavigation;
    private MotionToggle vpnHome,proxyHome,mtHome;
    private int transitionGeneration;
    private final long[] switchPendingUntil=new long[3];
    private final boolean[] switchDesired=new boolean[3];
    private void requestSwitch(int index,boolean desired,Runnable action){switchDesired[index]=desired;switchPendingUntil[index]=SystemClock.elapsedRealtime()+2000;action.run();render();}
    private void syncSwitch(MotionToggle control,int index,boolean actual,boolean enabled){
        if(actual==switchDesired[index] || SystemClock.elapsedRealtime()>=switchPendingUntil[index])switchPendingUntil[index]=0;
        boolean waiting=switchPendingUntil[index]>0;control.setChecked(waiting?switchDesired[index]:actual);control.setEnabled(enabled && !waiting);
    }
    private ConnectionView connectionControl;
    private int currentPage=0;
    private final String[] pageNames={"Колпак",Edition.ROOT?"Устройства":"Раздача","Telegram","Настройки"};
    private void showPage(int index,boolean animate){
        int previous=currentPage;currentPage=Edition.ROOT?(index==3||index==1?index:0):Math.max(0,Math.min(3,index));int generation=++transitionGeneration;
        boolean motion=animate && previous!=currentPage && android.animation.ValueAnimator.areAnimatorsEnabled();
        pageTitle.setText(pageNames[currentPage]);
        pageTitle.setTextColor(currentPage==0 ? ACCENT : INK);
        importButton.setVisibility(currentPage==0 ? View.VISIBLE : View.GONE);
        if(connectionControl!=null)connectionControl.foreground(currentPage==0);if(bottomNavigation!=null)bottomNavigation.select(Edition.ROOT&&currentPage==3?2:currentPage,motion);
        for(int i=0;i<pages.size();i++){LinearLayout page=pages.get(i);page.animate().cancel();page.animate().withEndAction(null);page.setVisibility(i==currentPage?View.VISIBLE:View.GONE);page.setAlpha(1);page.setTranslationX(0);page.setTranslationY(0);page.setScaleX(1);page.setScaleY(1);navigation.get(i).setSelected(i==currentPage);}
        pageScroll.scrollTo(0,0);
        if(motion){
            float direction=currentPage>previous?1:-1;
            LinearLayout outgoing=pages.get(previous),incoming=pages.get(currentPage);outgoing.setVisibility(View.VISIBLE);
            outgoing.animate().alpha(0).translationX(-dp(12)*direction).setDuration(180).withEndAction(()->{if(generation==transitionGeneration)outgoing.setVisibility(View.GONE);}).start();
            incoming.bringToFront();incoming.setAlpha(0);incoming.setTranslationX(dp(18)*direction);incoming.setScaleX(1);incoming.setScaleY(1);
            incoming.animate().alpha(1).translationX(0).scaleX(1).scaleY(1).setDuration(280).setInterpolator(new android.view.animation.PathInterpolator(.2f,.8f,.25f,1)).start();
        }
    }
    private MotionToggle serviceSwitch(LinearLayout parent,String title,String description){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(dp(64));
        LinearLayout labels=column();TextView name=text(title,15,INK);name.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));labels.addView(name);TextView status=text(description,11,MUTED);gap(labels,3);labels.addView(status);row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        MotionToggle control=new MotionToggle(this);control.setContentDescription(title);row.addView(control);parent.addView(row,new LinearLayout.LayoutParams(-1,-2));
        if(title.equals("Прокси"))state=status;else if(title.equals("MTProto"))telegramQuick=status;
        return control;
    }
    private void explain(LinearLayout parent,String title,String description){DisclosureView panel=new DisclosureView(this,title,description);disclosures.add(panel);parent.addView(panel,new LinearLayout.LayoutParams(-1,-2));}
    private SharedPreferences prefs;
    private JSONArray profiles;
    private EditText port,user,password,mtprotoPort;
    private Button mtprotoToggle,mtprotoCopy,mtprotoOpen;
    private TextView mtprotoStatus;
    private boolean pendingPhoneVpn=false;
    private long pendingPhoneVpnSince=0;
    private boolean vpnPermissionPending=false;
    private long vpnServiceRequestedAt=0;
    private Switch requireAuth,compatibleVpn,udp443;
    private Button probe;
    private boolean probing=false;
    private volatile int probeGeneration=0;
    private String probePhase="";
    private Spinner addresses;
    private Button serverChoice,udpServerChoice;
    private int selectedServer;
    private LinearLayout subscriptionCard;
    private TextView subscriptionName,subscriptionTraffic,subscriptionExpiry,subscriptionUpdated;
    private ProgressBar subscriptionProgress;
    private ImageButton refreshSubscription,importButton;
    private boolean refreshingSubscription;
    private android.animation.ValueAnimator refreshSpin;
    private Dialog serverPicker,mtQrDialog,journalDialog;
    private String mtQrIdentity="";
    private TextView state,details,serverDetails,hotspotDetails,addressText,pacAddress,pacHint;
    private Button pacCopy;
    private TextView ddnsInfo,ddnsPacAddress;
    private Button ddnsPacCopy;
    private Button start,hotspot,remove,updateSubscription;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private ArrayList<String> ips=new ArrayList<>();
    private String ipSignature="";
    private boolean hotspotAfterPermission=false;
    private int ticks=0;
    private final Runnable refresh=new Runnable(){ public void run(){ maybeStartPhoneVpn();render(); if(++ticks%3==0) refreshAddresses(); if(Edition.ROOT && currentPage==1 && ticks%5==0 && RootShare.devices.active() && deviceRefreshUntil==0) RootShare.refreshDevices(); handler.postDelayed(this,1000); } };

    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView text(String value,int size,int color){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setLineSpacing(dp(3),1);t.setFontFeatureSettings("kern");return t;}
    private void gap(LinearLayout parent,int height){View v=new View(this);parent.addView(v,new LinearLayout.LayoutParams(1,dp(height)));}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout card(LinearLayout parent,String step,String title){
        LinearLayout box=column();box.setPadding(dp(14),dp(16),dp(14),dp(16));GradientDrawable background=shape(CARD,22);box.setBackground(background);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(14);parent.addView(box,lp);
        if(!title.isEmpty()){TextView h=text(title,19,INK);h.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));box.addView(h);gap(box,14);}return box;
    }
    private void pair(LinearLayout parent,View left,View right){
        LinearLayout row=new LinearLayout(this);LinearLayout.LayoutParams a=new LinearLayout.LayoutParams(0,-2,1);a.rightMargin=dp(5);if(left instanceof Button && right instanceof Button)a.height=-1;row.addView(left,a);LinearLayout.LayoutParams b=new LinearLayout.LayoutParams(0,-2,1);b.leftMargin=dp(5);if(left instanceof Button && right instanceof Button)b.height=-1;row.addView(right,b);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(10);lp.bottomMargin=dp(6);parent.addView(row,lp);
    }
    private Button button(String title,boolean primary){
        Button b=new MotionButton(this);b.setText(title);b.setAllCaps(false);b.setTextSize(14);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setTextColor(new android.content.res.ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{primary?0xff79938a:0xff758287,primary?BG:INK}));
        GradientDrawable background=shape(primary?ACCENT:0xff2A2937,15);
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(primary?0x33507768:0x33a9d6c3),background,null));b.setMinHeight(dp(48));b.setMinWidth(0);b.setIncludeFontPadding(true);b.setSingleLine(false);b.setGravity(Gravity.CENTER);b.setPadding(dp(12),dp(12),dp(12),dp(12));
        return b;
    }
    private void addButton(LinearLayout p,Button b){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(10);lp.bottomMargin=dp(6);p.addView(b,lp);}
    private EditText field(LinearLayout parent,String label,String value,int type){
        TextView caption=text(label,12,MUTED);parent.addView(caption);gap(parent,5);
        EditText e=new EditText(this);e.setSingleLine(true);e.setTextSize(16);e.setTextColor(INK);e.setHintTextColor(MUTED);e.setInputType(type);e.setText(value);e.setPadding(dp(12),dp(10),dp(12),dp(10));GradientDrawable inputShape=shape(0xff14141E,14);inputShape.setStroke(dp(1),0xff474555);e.setBackground(inputShape);e.setSelectAllOnFocus(true);e.setMinHeight(dp(52));e.setIncludeFontPadding(true);parent.addView(e,new LinearLayout.LayoutParams(-1,-2));gap(parent,10);return e;
    }
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);apkUpdate=new ApkUpdate(this);if(Edition.ROOT)ClientLimits.init(this);
        prefs=getSharedPreferences("share",MODE_PRIVATE);
        if(saved!=null){pendingPhoneVpn=saved.getBoolean("pendingPhoneVpn",false);pendingPhoneVpnSince=saved.getLong("pendingPhoneVpnSince",SystemClock.elapsedRealtime());vpnPermissionPending=saved.getBoolean("vpnPermissionPending",false);vpnServiceRequestedAt=saved.getLong("vpnServiceRequestedAt",0);}
        if(!prefs.contains("password")){byte[] b=new byte[9];new SecureRandom().nextBytes(b);prefs.edit().putString("password",Base64.getUrlEncoder().withoutPadding().encodeToString(b)).putString("user","colpak").apply();}
        if(!prefs.contains("mtproto_secret"))prefs.edit().putString("mtproto_secret",MTProtoConfig.newSecret()).apply();
        try{profiles=new JSONArray(prefs.getString("profiles","[]"));}catch(Exception e){profiles=new JSONArray();}
        FrameLayout stage=new FrameLayout(this);ambient=new AmbientView(this);stage.addView(ambient,new FrameLayout.LayoutParams(-1,-1));LinearLayout root=column();stage.addView(root,new FrameLayout.LayoutParams(-1,-1));setContentView(stage);
        root.setOnApplyWindowInsetsListener((v,insets)->{ if(Build.VERSION.SDK_INT>=30){android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime());v.setPadding(a.left,a.top,a.right,a.bottom);}else v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets;});
        LinearLayout toolbar=new LinearLayout(this);toolbar.setGravity(Gravity.CENTER_VERTICAL);toolbar.setPadding(dp(20),dp(6),dp(16),dp(4));root.addView(toolbar,new LinearLayout.LayoutParams(-1,-2));
        pageTitle=text("Колпак",25,INK);pageTitle.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));toolbar.addView(pageTitle,new LinearLayout.LayoutParams(0,-2,1));
        TextView edition=text(Edition.ROOT?"ROOT":"VPN",12,MUTED);
        edition.setLetterSpacing(.08f);
        edition.setPadding(dp(10),dp(5),dp(10),dp(5));
        edition.setTextColor(ACCENT);
        edition.setBackground(shape(0xff382B22,10));
        ((LinearLayout.LayoutParams)pageTitle.getLayoutParams()).rightMargin=dp(6);
        LinearLayout.LayoutParams badge=new LinearLayout.LayoutParams(-2,-2);
        badge.rightMargin=dp(12);
        edition.setLayoutParams(badge);
        toolbar.addView(edition);
        importButton=ActionIcon.button(this,ActionIcon.Kind.ADD,"Добавить сервер или подписку");
        toolbar.addView(importButton,new LinearLayout.LayoutParams(dp(48),dp(48)));
        importButton.setOnClickListener(v->importDialog());
        pageScroll=new SwipeScrollView(this);pageScroll.listener(new SwipeScrollView.Listener(){
            public void drag(float distance){if(Edition.ROOT)return;if(android.animation.ValueAnimator.areAnimatorsEnabled()){LinearLayout page=pages.get(currentPage);page.animate().cancel();page.setTranslationX(Math.max(-dp(48),Math.min(dp(48),distance*.22f)));}}
            public void release(int direction){if(Edition.ROOT)return;int next=currentPage+direction;if(direction!=0 && next>=0 && next<pages.size()){pageScroll.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);showPage(next,true);}else{LinearLayout page=pages.get(currentPage);if(android.animation.ValueAnimator.areAnimatorsEnabled())page.animate().translationX(0).setDuration(180).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();else page.setTranslationX(0);}}
        });pageScroll.setFillViewport(true);pageScroll.setVerticalScrollBarEnabled(false);root.addView(pageScroll,new LinearLayout.LayoutParams(-1,0,1));
        FrameLayout pageHost=new FrameLayout(this);pageScroll.addView(pageHost);
        for(int i=0;i<4;i++){LinearLayout page=column();page.setPadding(dp(16),dp(4),dp(16),dp(16));pageHost.addView(page,new FrameLayout.LayoutParams(-1,-2));pages.add(page);}
        AnimatedNavigation nav=new AnimatedNavigation(this);bottomNavigation=nav;nav.setPadding(dp(4),0,dp(4),0);nav.setBackgroundColor(BG);LinearLayout.LayoutParams navLp=new LinearLayout.LayoutParams(-1,dp(70));root.addView(nav,navLp);
        String[] labels={"Главная",Edition.ROOT?"Устройства":"Раздача","Telegram","Настройки"};for(int i=0;i<4;i++){final int index=i;NavigationItem item=new NavigationItem(this,i,labels[i]);item.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x22a9d6c3),shape(0x00000000,18),null));if(!Edition.ROOT||i!=2)nav.addView(item,new LinearLayout.LayoutParams(0,-1,1));navigation.add(item);item.setOnClickListener(v->showPage(index,true));}
        
        LinearLayout content=pages.get(0);
        LinearLayout hero=column();
        content.addView(hero);
        LinearLayout heroRow=column();
        heroRow.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.addView(heroRow);
        connectionControl=new ConnectionView(this);
        connectionControl.setOnClickListener(v->{
            if(vpnHome!=null && vpnHome.isEnabled())vpnHome.performClick();
        });
        int height=dp(Math.min(350,Math.max(228,getResources().getConfiguration().screenHeightDp*.36f)));
        LinearLayout.LayoutParams scene=new LinearLayout.LayoutParams(-1,height);
        scene.setMargins(-dp(16),0,-dp(16),0);content.setClipToPadding(false);
        heroRow.addView(connectionControl,scene);
        connectionSubtitle=text("",16,INK);
        connectionSubtitle.setGravity(Gravity.CENTER);
        heroRow.addView(connectionSubtitle);
        gap(heroRow,16);
        vpnHome=serviceSwitch(hero,"VPN","Для приложений этого телефона");vpnHome.setOnClickListener(v->requestSwitch(0,vpnHome.isChecked(),this::togglePhoneVpn));((View)vpnHome.getParent()).setVisibility(View.GONE);
        proxyHome=serviceSwitch(hero,"Прокси","HTTP / SOCKS5 для устройств");proxyHome.setOnClickListener(v->requestSwitch(1,proxyHome.isChecked(),this::toggleProxy));
        mtHome=serviceSwitch(hero,"MTProto","Доступ к Telegram");mtHome.setOnClickListener(v->requestSwitch(2,mtHome.isChecked(),this::toggleMTProto));
        LinearLayout shortcuts=column();
        if(Edition.ROOT){
            ((View)proxyHome.getParent()).setVisibility(View.GONE);
            ((View)mtHome.getParent()).setVisibility(View.GONE);
            Button devices=button("Раздача",false),logs=button("Журнал",false);
            devices.setOnClickListener(v->showPage(1,true));
            logs.setOnClickListener(v->showJournal());
            devices.setCompoundDrawablesRelativeWithIntrinsicBounds(new ActionIcon(this,ActionIcon.Kind.DEVICES,ACCENT),null,null,null);
            logs.setCompoundDrawablesRelativeWithIntrinsicBounds(new ActionIcon(this,ActionIcon.Kind.LOG,ACCENT),null,null,null);
            pair(shortcuts,devices,logs);
            gap(content,8);
        }
        LinearLayout serverCard=card(content,"","");
        serverCard.setPadding(dp(12),dp(14),dp(12),dp(12));
        serverCard.setBackground(shape(CARD,24));
        serverCard.setPadding(dp(14),dp(12),dp(14),dp(12));
        content.addView(shortcuts);
        subscriptionCard=column();
        subscriptionCard.setPadding(dp(5),0,dp(5),dp(12));
        
        LinearLayout provider=new LinearLayout(this);
        provider.setGravity(Gravity.CENTER_VERTICAL);
        subscriptionCard.addView(provider);
        LinearLayout identity=column();
        provider.addView(identity,new LinearLayout.LayoutParams(0,-2,1));
        subscriptionName=text("",19,INK);
        subscriptionName.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        identity.addView(subscriptionName);
        subscriptionUpdated=text("",11,MUTED);
        identity.addView(subscriptionUpdated);
        refreshSubscription=ActionIcon.button(this,ActionIcon.Kind.REFRESH,"Обновить подписку");
        provider.addView(refreshSubscription,new LinearLayout.LayoutParams(dp(48),dp(48)));
        refreshSubscription.setOnClickListener(v->refreshSavedSubscription());
        gap(subscriptionCard,10);
        subscriptionProgress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        subscriptionProgress.setMax(1000);
        subscriptionProgress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff32484F));
        subscriptionProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        subscriptionCard.addView(subscriptionProgress,new LinearLayout.LayoutParams(-1,dp(12)));
        gap(subscriptionCard,6);
        LinearLayout quota=new LinearLayout(this);
        subscriptionCard.addView(quota);
        subscriptionTraffic=text("",12,INK);
        subscriptionExpiry=text("",12,MUTED);
        subscriptionExpiry.setGravity(Gravity.END);
        quota.addView(subscriptionTraffic,new LinearLayout.LayoutParams(0,-2,1));
        quota.addView(subscriptionExpiry,new LinearLayout.LayoutParams(0,-2,1));
        showSubscription();
        serverChoice=button("Выбрать сервер",false);
        udpServerChoice=button("Как TCP",false);
        for(Button route:new Button[]{serverChoice,udpServerChoice}){
            route.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            route.setPadding(dp(2),dp(8),dp(12),dp(8));
            route.setMinHeight(dp(48));route.setTextSize(17);
            route.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33FFC178),shape(Color.TRANSPARENT,12),null));
            route.setCompoundDrawablePadding(dp(8));
            route.setCompoundDrawablesRelativeWithIntrinsicBounds(null,null,new ActionIcon(this,ActionIcon.Kind.NEXT,MUTED),null);
            LinearLayout lane=new LinearLayout(this);lane.setGravity(Gravity.CENTER_VERTICAL);
            TextView tag=text(route==serverChoice?"TCP":"UDP",13,ACCENT);
            tag.setTypeface(Typeface.create("sans-serif-medium",0));
            lane.addView(tag,new LinearLayout.LayoutParams(dp(46),-2));
            lane.addView(route,new LinearLayout.LayoutParams(0,-2,1));
            serverCard.addView(lane);
            gap(serverCard,4);
        }
        serverChoice.setOnClickListener(v->chooseRoute(false));
        udpServerChoice.setOnClickListener(v->chooseRoute(true));
        serverDetails=text("",12,MUTED);
        serverDetails.setPadding(dp(8),dp(4),dp(8),0);
        serverCard.addView(serverDetails);
        inlineServers=column();
        gap(serverCard,12);serverCard.addView(subscriptionCard);
        content.addView(inlineServers);
        if(!Edition.ROOT){
            for(View toggle:new View[]{proxyHome,mtHome}){
                View row=(View)toggle.getParent();hero.removeView(row);shortcuts.addView(row);
            }
        }
        renderInlineServers();
        Button shareDetails=button("Данные для устройств  ↗",false);shareDetails.setOnClickListener(v->showPage(1,true));Button telegramDetails=button("Ссылка Telegram  ↗",false);telegramDetails.setOnClickListener(v->showPage(2,true));pair(content,shareDetails,telegramDetails);
        Button qrButton=button("QR-код MTProto",true);qrButton.setMinHeight(dp(60));qrButton.setCompoundDrawablePadding(dp(10));addButton(content,qrButton);qrButton.setOnClickListener(v->showMtprotoQr());
        if(Edition.ROOT){((View)shareDetails.getParent()).setVisibility(View.GONE);qrButton.setVisibility(View.GONE);}

        LinearLayout shareCard=card(pages.get(1),"","Прокси для устройств");
        details=text("",12,MUTED);shareCard.addView(details);start=button("Включить прокси",true);addButton(shareCard,start);start.setOnClickListener(v->toggleProxy());
        probe=button("Проверить",false);probe.setOnClickListener(v->probeInternet());Button accessSettings=button("Параметры",false);accessSettings.setOnClickListener(v->showPage(3,true));pair(shareCard,probe,accessSettings);
        LinearLayout connectCard=card(pages.get(1),"","Адрес подключения");
        addresses=new Spinner(this);connectCard.addView(addresses,new LinearLayout.LayoutParams(-1,dp(48)));addresses.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int i,long id){showAddress();}public void onNothingSelected(AdapterView<?> p){}});
        addressText=text("",22,INK);addressText.setTypeface(Typeface.create("monospace",Typeface.NORMAL));addressText.setTextIsSelectable(true);addressText.setPadding(0,dp(8),0,dp(8));connectCard.addView(addressText);
        Button copy=button("Копировать",false);copy.setOnClickListener(v->copyConnection());Button refreshIp=button("Обновить",false);refreshIp.setOnClickListener(v->{ipSignature="";refreshAddresses();});pair(connectCard,copy,refreshIp);
        explain(connectCard,"Как подключить устройство","Подключитесь к той же Wi-Fi-сети. В настройках Wi-Fi укажите HTTP-прокси: адрес и порт этого телефона. При отсутствии полей логина и пароля выключите авторизацию в параметрах. Системный Wi-Fi-прокси работает не для всех приложений.");
        LinearLayout pacCard=card(pages.get(1),"","Автонастройка PAC");
        pacAddress=text("",16,INK);pacAddress.setTextIsSelectable(true);pacCard.addView(pacAddress);
        pacHint=text("",12,MUTED);pacCard.addView(pacHint);
        pacCopy=button("Копировать адрес PAC",false);addButton(pacCard,pacCopy);
        pacCopy.setOnClickListener(v->{String url=pacUrl();if(url.isEmpty())return;
            ClipboardManager clipboard=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newPlainText("PAC",url));toast("Адрес автоматической конфигурации скопирован");});
        ddnsPacAddress=text("",14,INK);ddnsPacAddress.setTextIsSelectable(true);pacCard.addView(ddnsPacAddress);
        ddnsPacCopy=button("Копировать постоянный адрес",false);addButton(pacCard,ddnsPacCopy);
        ddnsPacCopy.setOnClickListener(v->{String url=domainPacUrl();if(!url.isEmpty()){((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("PAC",url));toast("Адрес скопирован");}});
        explain(pacCard,"Как подключить автоматически","В Wi-Fi или параметрах прокси клиента выберите Авто / PAC и вставьте адрес. PAC не передаёт логин и пароль и не является VPN для всех приложений. При отсутствии поддержки авторизации используйте доверенную сеть и при необходимости отключите авторизацию вручную.");
        LinearLayout wifiCard=card(pages.get(1),"","Wi-Fi");
        Button systemWifi=button("Точка доступа",false);systemWifi.setOnClickListener(v->openSystemHotspot());hotspot=button("Локальная сеть",false);hotspot.setOnClickListener(v->{if(ProxyService.hotspotOn || ProxyService.hotspotPending)send(ProxyService.HOTSPOT_OFF);else requestHotspot();});pair(wifiCard,systemWifi,hotspot);
        hotspotDetails=text("",12,MUTED);hotspotDetails.setTextIsSelectable(true);gap(wifiCard,10);wifiCard.addView(hotspotDetails);
        explain(wifiCard,"В чём разница","Точка доступа открывает системную раздачу мобильного интернета. Локальная сеть создаёт Wi-Fi только для доступа к прокси; надпись «Без интернета» на другом устройстве допустима. Телефону нужен собственный работающий интернет.");

        LinearLayout mtCard=card(pages.get(2),"","Telegram · MTProto");
        mtprotoStatus=text("",13,MUTED);mtCard.addView(mtprotoStatus);mtprotoToggle=button("Включить MTProto",true);addButton(mtCard,mtprotoToggle);mtprotoToggle.setOnClickListener(v->toggleMTProto());
        mtprotoCopy=button("Копировать",false);mtprotoCopy.setOnClickListener(v->telegramLink(false));mtprotoOpen=button("Открыть",false);mtprotoOpen.setOnClickListener(v->telegramLink(true));pair(mtCard,mtprotoCopy,mtprotoOpen);
        Button mtSettings=button("Настроить порт",false);addButton(mtCard,mtSettings);mtSettings.setOnClickListener(v->{showPage(3,true);settingsQuery.setText("Порты");});
        explain(mtCard,"Как подключить Telegram","На другом устройстве откройте ссылку и подтвердите подключение MTProto-прокси. На iPhone разрешите Telegram доступ к локальной сети. HTTP/SOCKS5 продолжит работать на своём порту.");

        addReleaseSettings(pages.get(3));
        addAdBlockSettings(pages.get(3));
        LinearLayout geoCard=card(pages.get(3),"","Геофайлы");geoFilesStatus=text("",13,MUTED);geoCard.addView(geoFilesStatus);geoCard.addView(text("GeoIP и GeoSite обновляются при подключении поддерживаемого профиля Happ.",12,MUTED));
        LinearLayout stabilityCard=card(pages.get(3),"","Совместимость VPN");
        compatibleVpn=new Switch(this);compatibleVpn.setText("Совместимый режим IPv4");compatibleVpn.setTextSize(14);compatibleVpn.setTextColor(INK);compatibleVpn.setMinHeight(dp(48));compatibleVpn.setChecked(prefs.getBoolean("vpn_compatible",true));stabilityCard.addView(compatibleVpn);
        udp443=new Switch(this);
        udp443.setText("Разрешить UDP/443 (QUIC)");
        udp443.setTextSize(14);
        udp443.setTextColor(INK);
        udp443.setMinHeight(dp(48));
        udp443.setChecked(prefs.getBoolean("vpn_udp443",!compatibleVpn.isChecked()));
        stabilityCard.addView(udp443);
        udp443.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean("vpn_udp443",on).apply());
        compatibleVpn.setOnCheckedChangeListener((v,on)->{
            prefs.edit().putBoolean("vpn_compatible",on).apply();
            if(!prefs.contains("vpn_udp443")) {
                udp443.setOnCheckedChangeListener(null);
                udp443.setChecked(!on);
                udp443.setOnCheckedChangeListener((control,allowed)->prefs.edit().putBoolean("vpn_udp443",allowed).apply());
            }
        });
        explain(stabilityCard,"Как работают настройки","Совместимый режим сохраняет IPv4, DNS через HTTPS внутри VPN и MTU "+PhoneVpnConfig.tunMtu(true,Edition.ROOT)+". UDP/443 можно включить отдельно. Другой IPv4 UDP доступен в обоих режимах. Чтобы изменить настройки, выключите личный VPN и включите его снова. В ROOT-версии раздача запускается автоматически при включённой точке доступа.");
        LinearLayout authCard=card(pages.get(3),"","Порты и доступ");
        LinearLayout proxyPortColumn=column(),mtPortColumn=column();
        port=field(proxyPortColumn,"HTTP / SOCKS5",prefs.getString("port","10808"),InputType.TYPE_CLASS_NUMBER);
        mtprotoPort=field(mtPortColumn,"MTPROTO",prefs.getString("mtproto_port","10809"),InputType.TYPE_CLASS_NUMBER);pair(authCard,proxyPortColumn,mtPortColumn);
        requireAuth=new Switch(this);requireAuth.setText("Логин и пароль");requireAuth.setTextSize(14);requireAuth.setTextColor(INK);requireAuth.setMinHeight(dp(48));requireAuth.setChecked(prefs.getBoolean("auth",true));authCard.addView(requireAuth);
        credentials=column();authCard.addView(credentials);
        user=field(credentials,"Логин",prefs.getString("user","colpak"),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        password=field(credentials,"Пароль",prefs.getString("password",""),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        CheckBox show=new CheckBox(this);show.setText("Показать пароль");show.setTextColor(MUTED);credentials.addView(show);show.setOnCheckedChangeListener((b,on)->{password.setInputType(InputType.TYPE_CLASS_TEXT|(on?InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD:InputType.TYPE_TEXT_VARIATION_PASSWORD));password.setSelection(password.length());});
        requireAuth.setOnCheckedChangeListener((v,on)->{save();render();});
        explain(authCard,"О доступе без пароля","Без авторизации прокси доступен устройствам вашей локальной сети. Защитите саму Wi-Fi-сеть паролем. Для изменения параметров остановите прокси; порты должны быть разными, от 1024 до 65535.");
        LinearLayout appsCard=card(pages.get(3),"","VPN · маршрутизация приложений");
        LinearLayout appRules=column();appsCard.addView(appRules);fold(appRules,"apps","Список приложений",false);
        Runnable updateAppCount=()->renderRuleRows(appRules,true);
        updateAppCount.run();
        RadioGroup modes=new RadioGroup(this);modes.setOrientation(RadioGroup.VERTICAL);
        RadioButton exclusion=new RadioButton(this),inclusion=new RadioButton(this);
        exclusion.setId(View.generateViewId());exclusion.setText("Выбранные мимо VPN");exclusion.setTextColor(INK);
        inclusion.setId(View.generateViewId());inclusion.setText("Только выбранные через VPN");inclusion.setTextColor(INK);
        modes.addView(exclusion);modes.addView(inclusion);appsCard.addView(modes);
        modes.check(prefs.getBoolean("vpn_apps_only",false)?inclusion.getId():exclusion.getId());
        modes.setOnCheckedChangeListener((group,id)->{prefs.edit().putBoolean("vpn_apps_only",id==inclusion.getId()).apply();updateAppCount.run();toast("Переподключите личный VPN");});
        Button pickApps=button("Выбрать приложения",false);addButton(appsCard,pickApps);pickApps.setOnClickListener(v->chooseVpnApps(updateAppCount));
        Button russianApps=button("Российские приложения — мимо VPN",false);addButton(appsCard,russianApps);
        russianApps.setOnClickListener(v->chooseRussianApps(modes,exclusion.getId(),updateAppCount));
        Button manualApp=button("＋ Добавить пакеты списком",true);addButton(appsCard,manualApp);
        manualApp.setOnClickListener(v->editRules(true,updateAppCount));
        explain(appsCard,"Как работают исключения","В режиме обхода выбранные приложения используют обычный интернет. В режиме «Только выбранные» остальные приложения идут напрямую. Не влияет на приложения других устройств, подключённых к раздаче. После изменения перезапустите личный VPN и Root-раздачу.");
        LinearLayout bypassCard=card(pages.get(3),"","PAC · исключения прокси");
        Switch bypassRu=new Switch(this);bypassRu.setText("Домены .ru, .su, .рф напрямую");bypassRu.setTextColor(INK);bypassRu.setChecked(prefs.getBoolean(PacServer.BYPASS_RU,false));bypassCard.addView(bypassRu);
        bypassRu.setOnCheckedChangeListener((v,on)->{prefs.edit().putBoolean(PacServer.BYPASS_RU,on).apply();toast("Обновите PAC на клиентском устройстве");});
        LinearLayout domainRules=column();bypassCard.addView(domainRules);fold(domainRules,"domains","Список доменов",false);
        Runnable updateDomains=()->renderRuleRows(domainRules,false);
        updateDomains.run();
        Button bypassAdd=button("＋ Добавить домены списком",true);addButton(bypassCard,bypassAdd);
        bypassAdd.setOnClickListener(v->editRules(false,updateDomains));
        explain(bypassCard,"Как работают исключения","Только для клиентов с автоматической конфигурацией PAC: выбранные домены и их поддомены идут напрямую, все остальные через прокси. Нужна системная точка доступа с интернетом; в локальной сети без интернета исключения могут не открываться. В ROOT Edition отдельный переключатель применяет эти домены и к прозрачной раздаче. Ручной прокси и MTProto не меняются.");
        LinearLayout ddnsCard=card(pages.get(3),"","Cloudflare DDNS · постоянный PAC");
        Switch ddnsEnabled=new Switch(this);ddnsEnabled.setText("Обновлять DNS автоматически");ddnsEnabled.setTextColor(INK);ddnsEnabled.setChecked(prefs.getBoolean(CloudflareDdns.ENABLED,false));ddnsCard.addView(ddnsEnabled);
        EditText domain=field(ddnsCard,"Поддомен",prefs.getString(CloudflareDdns.DOMAIN,""),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        EditText zone=field(ddnsCard,"Cloudflare Zone ID",prefs.getString(CloudflareDdns.ZONE,""),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        EditText token=field(ddnsCard,"API Token (DNS Edit)",prefs.getString(CloudflareDdns.TOKEN,""),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        token.setSaveEnabled(false);
        ddnsInfo=text("",12,MUTED);ddnsCard.addView(ddnsInfo);
        Button ddnsSave=button("Сохранить и выбрать текущую сеть",false);addButton(ddnsCard,ddnsSave);
        ddnsEnabled.setOnCheckedChangeListener((v,on)->{if(!on){prefs.edit().putBoolean(CloudflareDdns.ENABLED,false).apply();ProxyService.ddnsReadyDomain="";render();}});
        ddnsSave.setOnClickListener(v->{try{
            String name=domain.getText().toString().trim().toLowerCase(Locale.ROOT),z=zone.getText().toString().trim(),t=token.getText().toString().trim();
            String iface=CloudflareDdns.interfaceFor(chosenIp());
            if(ddnsEnabled.isChecked() && (!CloudflareDdns.validDomain(name)||!z.matches("[0-9a-fA-F]{32}")||t.isEmpty()||iface.isEmpty()))throw new IllegalArgumentException("Укажите поддомен, Zone ID, токен и выберите локальный IP в разделе Раздача");
            prefs.edit().putBoolean(CloudflareDdns.ENABLED,ddnsEnabled.isChecked()).putString(CloudflareDdns.DOMAIN,name).putString(CloudflareDdns.ZONE,z).putString(CloudflareDdns.TOKEN,t).putString(CloudflareDdns.IFACE,iface).apply();
            ProxyService.ddnsReadyDomain="";toast("Настройки сохранены");render();
        }catch(Exception e){toast(e.getMessage());}});
        explain(ddnsCard,"Как работает DDNS","Используйте отдельный поддомен и токен с правом DNS Edit только для своей зоны. Запись A будет публичной, DNS only, TTL 60. В DNS передаётся локальный IP; из интернета прокси не открывается. При смене интерфейса выберите сеть заново. Некоторые DNS блокируют частные IP. IP-ссылка остаётся резервным вариантом.");
        LinearLayout serverSettings=card(pages.get(3),"","Подписка и серверы");
        updateSubscription=button("Обновить",false);updateSubscription.setOnClickListener(v->refreshSavedSubscription());
        remove=button("Удалить сервер",false);remove.setOnClickListener(v->{
            if(profiles.length()==0)return;
            JSONArray snapshot=profiles;
            int index=selectedServer;
            new SheetBuilder(this).setTitle("Удалить сервер?").setMessage("Он будет удалён из списка локаций.")
                .setNegativeButton("Отмена",null)
                .setPositiveButton("Удалить",(d,w)->deleteLocations(snapshot,Collections.singleton(index))).show();
        });pair(serverSettings,updateSubscription,remove);loadServers();
        LinearLayout shCard=card(pages.get(3),"","Shizuku · расширенная раздача");
        TextView shStatus=text("",13,MUTED);shCard.addView(shStatus);
        shizukuNetwork=new ShizukuNetwork(this,shStatus);
        Button shConnect=button("Подключить Shizuku",false);addButton(shCard,shConnect);shConnect.setOnClickListener(v->shizukuNetwork.connect());
        Button shDiag=button("Диагностика сети",false);addButton(shCard,shDiag);shDiag.setOnClickListener(v->shizukuNetwork.call(1));
        Button shStart=button("Включить раздачу",false),shStop=button("Выключить",false);pair(shCard,shStart,shStop);
        shStart.setOnClickListener(v->shizukuNetwork.call(2));shStop.setOnClickListener(v->shizukuNetwork.call(3));
        explain(shCard,"Экспериментальный режим","Нужен запущенный Shizuku и разрешение. Управление раздачей зависит от Android и прошивки. При ошибке используйте системные настройки Wi-Fi. Фиксированный IP не обещается; PAC/DDNS работают независимо.");
        if(Edition.ROOT){
        LinearLayout rootCard=card(content,"","Раздача через VPN");
        content.removeView(rootCard);rootControls=rootCard;
        Button accessPoint=button("Точка доступа Android",false);addButton(rootCard,accessPoint);accessPoint.setOnClickListener(v->openSystemHotspot());
        Switch rootDirect=new Switch(this);rootDirect.setText(".ru, .su, .рф и свои домены напрямую");rootDirect.setTextColor(INK);rootDirect.setChecked(prefs.getBoolean("root_direct_ru",true));rootCard.addView(rootDirect);
        rootDirect.setOnCheckedChangeListener((v,on)->{prefs.edit().putBoolean("root_direct_ru",on).apply();toast("Переподключите личный VPN");});
        rootCard.addView(text("При включении VPN раздача запустится автоматически, как только будет доступна точка доступа Android.",13,MUTED));
        gap(rootCard,8);
        rootShareInfo=text(RootShare.status,13,ACCENT);rootCard.addView(rootShareInfo);
        Button rootStart=button("Включить Root-раздачу",false),rootStop=button("Остановить",false);pair(rootCard,rootStart,rootStop);
        rootStart.setOnClickListener(v->new SheetBuilder(this).setTitle("Экспериментальная Root-раздача").setMessage("Требуются активный личный VPN и системная точка доступа. Для клиентов будут добавлены временные маршруты в TUN и разрешения IPv4 FORWARD. Аппаратный/BPF offload может обходить их; это не kill switch. При наличии профиля Happ используются его правила на Xray; иначе работают локальные исключения Root. Проверьте IP клиента.").setNegativeButton("Отмена",null).setPositiveButton("Включить",(d,w)->{RootShare.start();render();}).show());
        rootStop.setOnClickListener(v->{RootShare.stop();render();});
        explain(rootCard,"Как работает Root","KernelSU должен разрешить этому приложению команду su. Режим не меняет DHCP, не отключает SELinux и не сбрасывает сетевые правила. При штатной остановке VPN собственные правила удаляются. При ошибке пользуйтесь PAC.");
        }
        if(Edition.ROOT){
            authCard.setVisibility(View.GONE);ddnsCard.setVisibility(View.GONE);shCard.setVisibility(View.GONE);
            bypassRu.setVisibility(View.GONE);
            // Keep custom domains available for the fallback routing when Happ is absent.
            ((TextView)bypassCard.getChildAt(0)).setText("ROOT · резервные исключения");
            
        }
        LinearLayout background=card(pages.get(3),"","Приложение");
        Switch keepRunning=new Switch(this);
        keepRunning.setText("Работать 24/7");
        keepRunning.setTextColor(INK);
        keepRunning.setMinHeight(dp(48));
        keepRunning.setChecked(prefs.getBoolean(ProxyService.KEEP_RUNNING,false));
        background.addView(keepRunning);
        keepRunning.setOnCheckedChangeListener((view,enabled)->{
            prefs.edit().putBoolean(ProxyService.KEEP_RUNNING,enabled).apply();
            if(enabled)notificationPermission();
            if(ProxyService.running || ProxyService.starting || ProxyService.hotspotOn || ProxyService.hotspotPending)
                send(ProxyService.REFRESH_BACKGROUND);
            if(PhoneVpnService.running || PhoneVpnService.starting){
                try{startForegroundService(new Intent(this,PhoneVpnService.class).setAction(ProxyService.REFRESH_BACKGROUND));}
                catch(Exception e){toast("Не удалось обновить режим VPN. Переподключите VPN.");}
            }
        });
        background.addView(text("Восстанавливает включённые службы, если Android перезапустит их в фоне. Смахивание из недавних приложений оставляет раздачу включённой.",12,MUTED));
        Button hide=button("Скрыть из недавних",false);
        addButton(background,hide);
        hide.setOnClickListener(v->hideFromRecents());
        if(Edition.ROOT){Button quickHide=button("Скрыть и оставить работать",false);addButton(content,quickHide);quickHide.setOnClickListener(v->{keepRunning.setChecked(true);hideFromRecents();});}
        background.addView(text("Если раздача останавливается при смахивании, сверните окно этой кнопкой. Открыть приложение снова можно с главного экрана или из уведомления.",12,MUTED));
        Button battery=button("Батарея",false);battery.setOnClickListener(v->new SheetBuilder(this).setTitle("Разрешите работу в фоне").setMessage("В настройках батареи найдите «Колпак · Раздача» и выберите «Без ограничений». На iQOO также разрешите фоновую активность / автозапуск, если эти пункты доступны. Не нажимайте «Принудительно остановить».").setNegativeButton("Закрыть",null).setPositiveButton("Открыть настройки",(d,w)->openSettings(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)).show());
        Button journal=button("Журнал",false);journal.setOnClickListener(v->showJournal());
        pair(background,battery,journal);
        explain(background,"Работа в фоне","VPN, прокси и локальная Wi-Fi-сеть работают при свёрнутом приложении. Разрешите фоновую работу и автозапуск в настройках iQOO. Выключение личного VPN оставляет раздачу работающей; остановка общего прокси выключает и личный VPN.");
        String version="";
        try{version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}
        catch(PackageManager.NameNotFoundException ignored){}
        organizeSettings(pages.get(3));
        TextView foot=text((Edition.ROOT?"Колпак ROOT":"Колпак")+"  "+version+"  ·  ARM64",11,MUTED);foot.setGravity(Gravity.CENTER);gap(pages.get(3),8);pages.get(3).addView(foot);
        if(Edition.ROOT){pages.get(1).removeAllViews();pages.get(1).addView(rootControls);LinearLayout dc=card(pages.get(1),"","Подключённые устройства");deviceSummary=text("Включите ROOT-раздачу",13,MUTED);dc.addView(deviceSummary);Button reload=button("Обновить",false);reload.setOnClickListener(v->refreshDevices());Button portalCopy=button("Страница клиента",false);pair(dc,reload,portalCopy);portalCopy.setOnClickListener(v->{if(ClientLimits.portal.isEmpty()){toast("Страница доступна при ROOT-раздаче");return;}((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Колпак",ClientLimits.portal));toast("Адрес скопирован");});Button addName=button("＋ Имя по MAC",false);addButton(dc,addName);addName.setOnClickListener(v->editDeviceName(""));deviceRows=column();dc.addView(deviceRows);fold(deviceRows,"devices","Список устройств",true);pageScroll.pullRefresh(()->currentPage==1,this::refreshDevices);explain(dc,"Как считается трафик","IPv4, пересылка между точкой доступа и VPN. Счётчики за текущий сеанс с момента обнаружения клиента. Аппаратный offload, IPv6 и ручной HTTP/SOCKS-прокси могут не учитываться. MAC может меняться, при переназначении IP счётчик относится к адресу, а не к MAC; Активность оценивается по трафику и ARP; STALE не означает отключение. Потяните список вниз для повторной проверки.");}
        showPage(saved==null?0:saved.getInt("page",0),false);refreshAddresses();render();
    }
    private Dialog detail;
    private Dialog screen(String title,LinearLayout panel,boolean scroll){
        Dialog d=new Dialog(this,android.R.style.Theme_Material_NoActionBar);
        LinearLayout frame=column();frame.setBackgroundColor(BG);
        frame.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;
        });
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(12),dp(8),dp(16),dp(12));
        ImageButton back=ActionIcon.button(this,ActionIcon.Kind.BACK,"Назад");
        header.addView(back,new LinearLayout.LayoutParams(dp(48),dp(48)));
        back.setOnClickListener(v->d.dismiss());TextView caption=text(title,21,INK);
        caption.setPadding(dp(14),0,0,0);header.addView(caption,new LinearLayout.LayoutParams(0,-2,1));frame.addView(header);
        if(scroll){
            ScrollView viewport=new ScrollView(this);viewport.addView(panel,new ScrollView.LayoutParams(-1,-2));
            frame.addView(viewport,new LinearLayout.LayoutParams(-1,0,1));
        }else frame.addView(panel,new LinearLayout.LayoutParams(-1,0,1));
        d.setContentView(frame);d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        d.getWindow().setWindowAnimations(android.R.style.Animation_InputMethod);
        return d;
    }
    private EditText settingsQuery;
    private void organizeSettings(LinearLayout page){
        ArrayList<LinearLayout> sections=new ArrayList<>();
        for(int i=0;i<page.getChildCount();i++){
            View child=page.getChildAt(i);
            if(child instanceof LinearLayout && child.getVisibility()==View.VISIBLE)
                sections.add((LinearLayout)child);
        }
        page.removeAllViews();
        page.setFocusableInTouchMode(true);
        settingsQuery=field(page,"Поиск в настройках","",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        settingsQuery.setHint("Например, DNS или обновления");
        ArrayList<View> rows=new ArrayList<>();
        ArrayList<String> keys=new ArrayList<>();
        for(LinearLayout body:sections){
            TextView heading=(TextView)body.getChildAt(0);
            String name=heading.getText().toString();
            String hint=name.startsWith("Обнов")?"Версия, загрузка и установка APK":
                name.startsWith("Блок")?"Фильтры и исключения":
                name.startsWith("Гео")?"Базы доменов и IP":
                name.startsWith("Совм")?"DNS, MTU и UDP":
                name.startsWith("Порты")?"Telegram, прокси и пароль":
                name.startsWith("VPN")?"Выбор приложений":
                name.startsWith("Cloudflare")?"Адрес для подключения":
                name.startsWith("Подпис")?"Управление профилем":
                name.startsWith("Shizuku")?"Доступ к точке Wi-Fi":
                name.equals("Приложение")?"Работа в фоне, батарея и журнал":"Домены и правила доступа";
            body.removeViewAt(0);body.removeViewAt(0);
            body.setBackground(null);body.setPadding(dp(15),0,dp(15),dp(14));body.setVisibility(View.GONE);
            LinearLayout group=column();group.setBackground(shape(CARD,5));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(1);page.addView(group,lp);
            LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setPadding(dp(16),dp(14),dp(14),dp(14));
            LinearLayout labels=column();heading.setTextSize(16);labels.addView(heading);gap(labels,3);labels.addView(text(hint,13,MUTED));
            bar.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
            ImageView arrow=new ImageView(this);arrow.setImageDrawable(new ActionIcon(this,ActionIcon.Kind.DOWN,MUTED));bar.addView(arrow,new LinearLayout.LayoutParams(dp(24),dp(24)));
            group.addView(bar);
            arrow.setImageDrawable(new ActionIcon(this,ActionIcon.Kind.NEXT,MUTED));
            bar.setFocusable(true);bar.setContentDescription(name+", "+hint);
            bar.setOnClickListener(v->{
                if(detail!=null&&detail.isShowing() || body.getParent()!=null)return;
                body.setVisibility(View.VISIBLE);
                Dialog d=screen(name,body,true);detail=d;
                d.setOnDismissListener(ignored->{
                    if(body.getParent() instanceof ViewGroup)((ViewGroup)body.getParent()).removeView(body);
                    if(detail==d)detail=null;
                });
                d.show();
            });
            rows.add(group);keys.add((name+" "+hint).toLowerCase(java.util.Locale.ROOT));
        }
        TextView empty=text("Раздел не найден. Попробуйте другое слово.",14,MUTED);empty.setVisibility(View.GONE);page.addView(empty);
        settingsQuery.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(android.text.Editable s){
                String q=s.toString().trim().toLowerCase(java.util.Locale.ROOT);
                boolean any=false;
                for(int i=0;i<rows.size();i++){boolean found=keys.get(i).contains(q);any|=found;rows.get(i).setVisibility(found?View.VISIBLE:View.GONE);}
                empty.setVisibility(any?View.GONE:View.VISIBLE);
            }
        });
    }
    private void showJournal(){
        if(journalDialog!=null && journalDialog.isShowing())return;
        LinearLayout panel=column();panel.setPadding(dp(16),dp(8),dp(16),dp(8));
        Spinner filter=new Spinner(this);setSpinner(filter,Arrays.asList(LogJournal.FILTERS));panel.addView(filter,new LinearLayout.LayoutParams(-1,-2));
        EditText search=field(panel,"Поиск по домену, IP или тексту","",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setHint("Домен, IP или ошибка");
        Switch live=new Switch(this);live.setText("Автообновление");live.setTextColor(INK);live.setChecked(true);panel.addView(live);
        TextView count=text("Загрузка журнала…",12,MUTED);panel.addView(count);
        ListView list=new ListView(this);list.setDivider(null);list.setCacheColorHint(Color.TRANSPARENT);
        ArrayAdapter<String> rows=new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,new ArrayList<>()){
            @Override public View getView(int position,View convert,ViewGroup parent){
                TextView v=convert instanceof TextView?(TextView)convert:text("",12,INK);
                v.setTypeface(Typeface.MONOSPACE);v.setTextSize(12);String line=getItem(position);v.setText(line);
                v.setTextColor(line.contains("ERROR")||line.contains("Ошибка")?0xffffa69b:line.contains("WARN")?0xffffd188:INK);
                v.setBackgroundColor(position%2==0?0xff14141E:CARD);
                v.setPadding(dp(10),dp(9),dp(10),dp(9));
                v.setLayoutParams(new AbsListView.LayoutParams(-1,-2));return v;
            }
        };
        list.setAdapter(rows);panel.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        Dialog dialog=screen("Журнал · "+ProxyService.activeEngine,panel,false);
        journalDialog=dialog;
        java.util.concurrent.ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
        final boolean[] closed={false},busy={false},queued={false};
        final long[] request={0},lastRevision={-1};
        final List<String>[] shown=new List[]{Collections.emptyList()};
        final Runnable[] launch=new Runnable[1];
        launch[0]=()->{
            if(closed[0]||!dialog.isShowing())return;
            if(busy[0]){queued[0]=true;return;}
            busy[0]=true;queued[0]=false;
            long seq=request[0];int f=filter.getSelectedItemPosition();String q=search.getText().toString();
            worker.execute(()->{
                LogJournal.Preview result=ProxyService.journalPreview(f,q);
                handler.post(()->{
                    busy[0]=false;
                    if(closed[0]||!dialog.isShowing())return;
                    if(seq==request[0]){
                        boolean bottom=rows.getCount()==0||list.getLastVisiblePosition()>=rows.getCount()-1;
                        int first=list.getFirstVisiblePosition(),top=list.getChildCount()==0?0:list.getChildAt(0).getTop();
                        if(!result.lines.equals(shown[0])){
                            String anchor=first>=0&&first<shown[0].size()?shown[0].get(first):null;
                            shown[0]=result.lines;rows.setNotifyOnChange(false);rows.clear();rows.addAll(result.lines);rows.notifyDataSetChanged();
                            if(bottom&&rows.getCount()>0)list.setSelection(rows.getCount()-1);
                            else if(anchor!=null){int pos=result.lines.indexOf(anchor);if(pos>=0)list.setSelectionFromTop(pos,top);}
                        }
                        lastRevision[0]=result.revision;
                        count.setText("Показано: "+result.lines.size()+" из "+result.total+" · максимум 500");
                    }
                    if(queued[0]||seq!=request[0])launch[0].run();
                });
            });
        };
        Runnable changed=()->{request[0]++;launch[0].run();};
        Button refresh=button("Обновить",false),copy=button("Копировать",false);pair(panel,refresh,copy);
        refresh.setOnClickListener(v->changed.run());copy.setOnClickListener(v->{
            ClipData clip=ClipData.newPlainText("Журнал Колпак",String.join("\n",shown[0]));
            if(Build.VERSION.SDK_INT>=33){PersistableBundle extras=new PersistableBundle();extras.putBoolean("android.content.extra.IS_SENSITIVE",true);clip.getDescription().setExtras(extras);}
            ((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(clip);toast("Показанные записи скопированы");
        });
        Button export=button("Экспорт TXT",false);export.setOnClickListener(v->{
            Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain");
            intent.putExtra(Intent.EXTRA_TITLE,"Colpak-journal-"+new java.text.SimpleDateFormat("yyyyMMdd-HHmmss",Locale.ROOT).format(new Date())+".txt");
            try{startActivityForResult(intent,42);}catch(Exception e){toast("Не удалось открыть сохранение: "+e.getMessage());}
        });
        Button clear=button("Очистить…",false);pair(panel,export,clear);clear.setOnClickListener(v->new SheetBuilder(this).setTitle("Очистка журнала").setItems(new String[]{"Старше 15 минут","Старше часа","Все записи"},(d,i)->{if(i==2)ProxyService.clearLogs();else ProxyService.clearOldLogs(i==0?900000L:3600000L);changed.run();}).setNegativeButton("Отмена",null).show());
        filter.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int i,long id){changed.run();}public void onNothingSelected(AdapterView<?> p){}});
        Runnable searchUpdate=()->changed.run();
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int c){handler.removeCallbacks(searchUpdate);handler.postDelayed(searchUpdate,300);}public void afterTextChanged(android.text.Editable e){}});
        Runnable poll=new Runnable(){public void run(){if(closed[0]||!dialog.isShowing())return;if(live.isChecked()&&(dialog.getWindow()!=null&&dialog.getWindow().getDecorView().hasWindowFocus())&&!busy[0]&&lastRevision[0]!=ProxyService.journalRevision())launch[0].run();handler.postDelayed(this,2000);}};
        dialog.setOnDismissListener(d->{closed[0]=true;handler.removeCallbacks(poll);handler.removeCallbacks(searchUpdate);worker.shutdownNow();if(journalDialog==dialog)journalDialog=null;});
        dialog.show();changed.run();handler.postDelayed(poll,2000);
    }
    private void chooseRussianApps(RadioGroup modes,int exclusionId,Runnable changed){
        java.util.TreeMap<String,String> matched=new java.util.TreeMap<>();
        Intent intent=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for(android.content.pm.ResolveInfo app:getPackageManager().queryIntentActivities(intent,0)){
            String pkg=app.activityInfo.packageName;
            if(!pkg.equals(getPackageName())&&RussianApps.matches(pkg))matched.put(pkg,app.loadLabel(getPackageManager())+" · "+pkg);
        }
        if(matched.isEmpty()){toast("Российские приложения из встроенного списка не найдены. Можно добавить вручную.");return;}
        ArrayList<String> packages=new ArrayList<>(matched.keySet());
        packages.sort((x,y)->matched.get(x).compareToIgnoreCase(matched.get(y)));
        String[] labels=new String[packages.size()];boolean[] checked=new boolean[packages.size()];Arrays.fill(checked,true);
        for(int i=0;i<packages.size();i++)labels[i]=matched.get(packages.get(i));
        boolean wasOnly=prefs.getBoolean("vpn_apps_only",false);
        new SheetBuilder(this).setTitle(wasOnly?"Перейти в режим обхода VPN?":"Российские приложения — мимо VPN")
            .setMultiChoiceItems(labels,checked,(d,i,on)->checked[i]=on)
            .setNegativeButton("Отмена",null)
            .setPositiveButton(wasOnly?"Сменить режим и сохранить":"Добавить исключения",(d,w)->{
                Set<String> selected=wasOnly?new HashSet<>():new HashSet<>(prefs.getStringSet("vpn_app_exclusions",Collections.emptySet()));
                for(int i=0;i<packages.size();i++)if(checked[i])selected.add(packages.get(i));
                prefs.edit().putBoolean("vpn_apps_only",false).putStringSet("vpn_app_exclusions",selected).apply();
                modes.check(exclusionId);changed.run();toast("Мимо VPN: "+selected.size()+". Переподключите VPN и ROOT-раздачу.");
            }).show();
    }
    private TreeSet<String> routingEntries(boolean apps){
        TreeSet<String> entries=new TreeSet<>();
        if(apps)entries.addAll(prefs.getStringSet("vpn_app_exclusions",Collections.emptySet()));
        else for(String value:prefs.getString(PacServer.BYPASS_CUSTOM,"").split(","))if(!value.trim().isEmpty())entries.add(value.trim());
        return entries;
    }
    private void saveRoutingEntries(boolean apps,Set<String> entries){
        if(apps)prefs.edit().putStringSet("vpn_app_exclusions",new HashSet<>(entries)).apply();
        else prefs.edit().putString(PacServer.BYPASS_CUSTOM,String.join(",",entries)).apply();
        toast(apps?"Сохранено. Переподключите личный VPN":"Сохранено. Обновите PAC или переподключите Root-раздачу");
    }
    private void renderRuleRows(LinearLayout container,boolean apps){
        container.removeAllViews();
        TreeSet<String> entries=routingEntries(apps);
        int tint=apps?0xffFFC178:0xffFFC178;
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=text(apps?"Приложения":"Домены",18,INK);title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));top.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView count=text(String.valueOf(entries.size()),14,tint);count.setBackground(shape(0xff403128,12));count.setPadding(dp(12),dp(5),dp(12),dp(5));top.addView(count);container.addView(top);
        gap(container,6);container.addView(text(apps?"Уникальные имена пакетов":"Основной домен и все его поддомены",12,MUTED));
        if(entries.isEmpty()){gap(container,10);container.addView(text("Пока нет правил",13,MUTED));return;}
        EditText search=new EditText(this);search.setSingleLine(true);search.setTextSize(14);search.setTextColor(INK);search.setHintTextColor(MUTED);search.setHint("Найти правило");search.setPadding(dp(12),0,dp(12),0);search.setBackground(shape(0xff2A2937,12));container.addView(search,new LinearLayout.LayoutParams(-1,dp(44)));gap(container,8);
        LinearLayout list=column();list.setBackground(shape(0xff22222E,14));container.addView(list);
        Map<String,View> rows=new LinkedHashMap<>();
        for(String entry:entries){
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(12),dp(5),dp(4),dp(5));
            TextView type=text(apps?"▦":"◎",19,tint);type.setGravity(Gravity.CENTER);row.addView(type,new LinearLayout.LayoutParams(dp(36),dp(44)));
            LinearLayout labels=column();labels.addView(text(apps?entry:"*."+entry,14,INK));
            if(!apps)labels.addView(text("Включая "+entry,11,MUTED));
            row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
            Button remove=new Button(this);remove.setText("×");remove.setTextSize(23);remove.setTextColor(MUTED);remove.setBackgroundColor(Color.TRANSPARENT);remove.setContentDescription("Удалить "+entry);
            row.addView(remove,new LinearLayout.LayoutParams(dp(48),dp(48)));
            remove.setOnClickListener(v->{remove.setEnabled(false);Runnable finish=()->{TreeSet<String> next=routingEntries(apps);next.remove(entry);saveRoutingEntries(apps,next);renderRuleRows(container,apps);};if(android.animation.ValueAnimator.areAnimatorsEnabled())row.animate().alpha(0).translationX(dp(18)).setDuration(180).withEndAction(finish).start();else finish.run();});
            list.addView(row,new LinearLayout.LayoutParams(-1,-2));rows.put(entry,row);
        }
        TextView nothing=text("Совпадений нет",13,MUTED);nothing.setVisibility(View.GONE);container.addView(nothing);
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int n,int after){}
            public void onTextChanged(CharSequence s,int st,int before,int n){String q=s.toString().trim().toLowerCase(Locale.ROOT);if(q.startsWith("*."))q=q.substring(2);int shown=0;for(Map.Entry<String,View> e:rows.entrySet()){boolean match=e.getKey().toLowerCase(Locale.ROOT).contains(q);e.getValue().setVisibility(match?View.VISIBLE:View.GONE);if(match)shown++;}nothing.setVisibility(shown==0?View.VISIBLE:View.GONE);}
            public void afterTextChanged(android.text.Editable e){}
        });
    }
    private void editRules(boolean apps,Runnable changed){
        LinearLayout panel=column();panel.setPadding(dp(20),dp(8),dp(20),dp(8));
        panel.addView(text("По одному на строку, либо через запятую. Повторы будут объединены.",13,MUTED));
        EditText input=new EditText(this);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);input.setGravity(Gravity.TOP);input.setMinLines(4);input.setMaxLines(8);input.setHint(apps?"com.example.app\ncom.example.other":"*.colpak-safe.ru\nexample.net");panel.addView(input,new LinearLayout.LayoutParams(-1,-2));
        AlertDialog dialog=new SheetBuilder(this).setTitle(apps?"Добавление пакетов":"Добавление доменов").setView(panel).setNegativeButton("Отмена",null).setPositiveButton("Добавить",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                TreeSet<String> entries=routingEntries(apps);
                int previousCount=entries.size();
                String raw=input.getText().toString().trim();
                if(raw.isEmpty())throw new IllegalArgumentException("Введите хотя бы одно правило");
                if(apps){for(String entry:raw.split("[,;\\s]+")){if(!entry.matches("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+"))throw new IllegalArgumentException("Неверный пакет: "+entry);entries.add(entry);}}
                else{String normalized=PacServer.normalizeDomains(raw);if(normalized.isEmpty())throw new IllegalArgumentException("Введите корректный домен");entries.addAll(Arrays.asList(normalized.split(",")));if(entries.size()>97)throw new IllegalArgumentException("Максимум 97 своих исключений");}
                if(entries.size()==previousCount){input.setError("Все эти правила уже есть в списке");return;}
                saveRoutingEntries(apps,entries);changed.run();dialog.dismiss();toast("Добавлено: "+(entries.size()-previousCount)+" · повторы пропущены");
            }catch(IllegalArgumentException e){input.setError(e.getMessage());}
        }));dialog.show();
    }
    private void chooseVpnApps(Runnable changed){
        java.util.TreeMap<String,String> available=new java.util.TreeMap<>();
        Intent intent=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for(android.content.pm.ResolveInfo app:getPackageManager().queryIntentActivities(intent,0)){
            String pkg=app.activityInfo.packageName;if(!pkg.equals(getPackageName()))available.put(pkg,app.loadLabel(getPackageManager())+" · "+pkg);
        }
        Set<String> selected=new HashSet<>(prefs.getStringSet("vpn_app_exclusions",Collections.emptySet()));
        for(String pkg:selected)if(!available.containsKey(pkg))available.put(pkg,pkg);
        ArrayList<String> packages=new ArrayList<>(available.keySet());packages.sort((a,b)->available.get(a).compareToIgnoreCase(available.get(b)));
        String[] labels=new String[packages.size()];boolean[] checked=new boolean[packages.size()];
        for(int i=0;i<packages.size();i++){labels[i]=available.get(packages.get(i));checked[i]=selected.contains(packages.get(i));}
        new SheetBuilder(this).setTitle(prefs.getBoolean("vpn_apps_only",false)?"Приложения через VPN":"Приложения вне VPN").setMultiChoiceItems(labels,checked,(d,i,on)->{if(on)selected.add(packages.get(i));else selected.remove(packages.get(i));})
            .setNegativeButton("Отмена",null).setPositiveButton("Сохранить",(d,w)->{prefs.edit().putStringSet("vpn_app_exclusions",selected).apply();changed.run();toast("Переподключите личный VPN");}).show();
    }
    private void togglePhoneVpn(){
        if(PhoneVpnService.stopping){render();return;}
        if(pendingPhoneVpn || PhoneVpnService.running || PhoneVpnService.starting || vpnPermissionPending || vpnServiceRequestedAt>0){pendingPhoneVpn=false;vpnPermissionPending=false;vpnServiceRequestedAt=0;PhoneVpnService.stop(this);if(Edition.ROOT && (ProxyService.running||ProxyService.starting))send(ProxyService.STOP);render();return;}
        if(!ProxyService.running && !ProxyService.starting){if(!saveAndValidate())return;if(Edition.ROOT)prefs.edit().putBoolean("mtproto_enabled",false).apply();notificationPermission();send(ProxyService.START);}
        pendingPhoneVpn=true;pendingPhoneVpnSince=SystemClock.elapsedRealtime();maybeStartPhoneVpn();render();
    }
    private void maybeStartPhoneVpn(){
        if(vpnServiceRequestedAt>0 && (PhoneVpnService.running||PhoneVpnService.starting||PhoneVpnService.stopping))vpnServiceRequestedAt=0;
        if(vpnServiceRequestedAt>0&&SystemClock.elapsedRealtime()-vpnServiceRequestedAt>10000){vpnServiceRequestedAt=0;stopIdleRootProxy();toast("VPN не запустился. Проверьте журнал.");}
        if(!pendingPhoneVpn || PhoneVpnService.stopping)return;
        if(PhoneVpnService.running || PhoneVpnService.starting){pendingPhoneVpn=false;return;}
        if(ProxyService.running){if(!hasWindowFocus())return;pendingPhoneVpn=false;try{Intent permission=android.net.VpnService.prepare(this);if(permission!=null){vpnPermissionPending=true;startActivityForResult(permission,41);}else startPhoneVpnService();}catch(Exception e){vpnPermissionPending=false;stopIdleRootProxy();toast("Не удалось запросить VPN: "+e.getMessage());}return;}
        long elapsed=SystemClock.elapsedRealtime()-pendingPhoneVpnSince;
        if(!ProxyService.starting && elapsed>1800){pendingPhoneVpn=false;stopIdleRootProxy();toast(ProxyService.error.isEmpty()?"VPN не включён: прокси не запустился.":ProxyService.error);}
        else if(elapsed>210000){pendingPhoneVpn=false;send(ProxyService.STOP);toast("Запуск превысил лимит времени. Проверьте журнал.");}
    }
    private void stopIdleRootProxy(){if(Edition.ROOT&&!ProxyService.mtgRunning&&!ProxyService.mtgStarting&&!ProxyService.hotspotOn&&!ProxyService.hotspotPending&&(ProxyService.running||ProxyService.starting))send(ProxyService.STOP);}
    private void startPhoneVpnService(){if(!ProxyService.running){toast("Сначала запустите основной прокси");return;}vpnServiceRequestedAt=SystemClock.elapsedRealtime();try{startForegroundService(new Intent(this,PhoneVpnService.class));}catch(Exception e){vpnServiceRequestedAt=0;stopIdleRootProxy();toast("Не удалось включить VPN: "+e.getMessage());}}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==41){boolean wanted=vpnPermissionPending;vpnPermissionPending=false;if(result==RESULT_OK&&wanted)startPhoneVpnService();else{stopIdleRootProxy();if(result!=RESULT_OK)toast("Android не выдал разрешение на VPN");}}else if(request==42&&result==RESULT_OK&&data!=null&&data.getData()!=null){Uri uri=data.getData();new Thread(()->{try(java.io.OutputStream out=getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new java.io.IOException("Нет доступа к файлу");out.write(ProxyService.filteredLogs(0,"").getBytes(java.nio.charset.StandardCharsets.UTF_8));runOnUiThread(()->toast("Журнал сохранён в TXT"));}catch(Exception e){runOnUiThread(()->toast("Ошибка сохранения: "+e.getMessage()));}},"journal-export").start();}}
    @Override protected void onSaveInstanceState(Bundle state){state.putInt("page",currentPage);state.putBoolean("pendingPhoneVpn",pendingPhoneVpn);state.putLong("pendingPhoneVpnSince",pendingPhoneVpnSince);state.putBoolean("vpnPermissionPending",vpnPermissionPending);state.putLong("vpnServiceRequestedAt",vpnServiceRequestedAt);super.onSaveInstanceState(state);}
    private void toggleMTProto(){
        if(ProxyService.mtgRunning || ProxyService.mtgStarting){prefs.edit().putBoolean("mtproto_enabled",false).apply();send(ProxyService.MT_STOP);return;}
        try {
            int number=Integer.parseInt(mtprotoPort.getText().toString());
            int upstream=ProxyService.running?ProxyService.activePort:Integer.parseInt(port.getText().toString());
            MTProtoConfig.validate(number,upstream,prefs.getString("mtproto_secret",""));
            save();prefs.edit().putBoolean("mtproto_enabled",true).apply();
            if(ProxyService.running)send(ProxyService.MT_START);
            else {if(!saveAndValidate())return;notificationPermission();send(ProxyService.START);}
        }catch(Exception e){toast(e instanceof NumberFormatException?"Порт MTProto должен быть числом":e.getMessage());}
    }
    private void telegramLink(boolean open){
        if(!ProxyService.mtgRunning){toast("Сначала запустите MTProto");return;}
        try {
            String ip=chosenIp();if(ip.isEmpty())throw new IllegalArgumentException("Включите раздачу и выберите локальный IP в разделе подключения");
            String link=MTProtoConfig.link(ip,ProxyService.mtgPort,ProxyService.mtgSecret);
            if(open){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(link)));}catch(Exception e){toast("Откройте скопированную ссылку на устройстве с Telegram");}return;}
            ClipboardManager c=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);ClipData clip=ClipData.newPlainText("MTProto Telegram",link);
            if(Build.VERSION.SDK_INT>=33){PersistableBundle extras=new PersistableBundle();extras.putBoolean("android.content.extra.IS_SENSITIVE",true);clip.getDescription().setExtras(extras);}c.setPrimaryClip(clip);toast("Ссылка MTProto скопирована. Откройте её на подключённом устройстве");
        }catch(Exception e){toast(e.getMessage());}
    }
    private void showMtprotoQr(){
        if(!ProxyService.mtgRunning){toast("Сначала включите MTProto переключателем на главной");return;}
        try{
            String ip=chosenIp();if(ip.isEmpty())throw new IllegalArgumentException("Включите Wi-Fi или раздачу и выберите адрес в разделе «Раздача»");
            String link=MTProtoConfig.link(ip,ProxyService.mtgPort,ProxyService.mtgSecret);
            com.google.zxing.common.BitMatrix matrix=ProxyQr.encode(link,768);int width=matrix.getWidth(),height=matrix.getHeight();
            int[] pixels=new int[width*height];for(int y=0;y<height;y++)for(int x=0;x<width;x++)pixels[y*width+x]=matrix.get(x,y)?0xff000000:0xffffffff;
            android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(pixels,width,height,android.graphics.Bitmap.Config.ARGB_8888);
            LinearLayout content=column();content.setPadding(dp(20),dp(8),dp(20),dp(8));
            ImageView qr=new ImageView(this);android.graphics.drawable.BitmapDrawable qrDrawable=new android.graphics.drawable.BitmapDrawable(getResources(),bitmap);qrDrawable.setFilterBitmap(false);qrDrawable.setDither(false);qr.setImageDrawable(qrDrawable);qr.setAdjustViewBounds(true);qr.setScaleType(ImageView.ScaleType.FIT_CENTER);qr.setContentDescription("QR-код ссылки подключения MTProto");qr.setBackgroundColor(Color.WHITE);content.addView(qr,new LinearLayout.LayoutParams(-1,-2));
            TextView endpoint=text(ip+":"+ProxyService.mtgPort,17,INK);endpoint.setGravity(Gravity.CENTER);endpoint.setTypeface(Typeface.MONOSPACE);gap(content,12);content.addView(endpoint);
            TextView instruction=text("Подключите другое устройство к той же Wi-Fi-сети, отсканируйте код и подтвердите прокси в Telegram.",13,MUTED);instruction.setGravity(Gravity.CENTER);gap(content,8);content.addView(instruction);
            ScrollView scroll=new ScrollView(this);scroll.addView(content);scroll.setFillViewport(false);
            if(mtQrDialog!=null)mtQrDialog.dismiss();mtQrIdentity=link;
            AlertDialog dialog=new SheetBuilder(this).setTitle("QR-код MTProto").setView(scroll).setPositiveButton("Закрыть",null).setNeutralButton("Копировать ссылку",(d,w)->telegramLink(false)).create();mtQrDialog=dialog;dialog.show();
        }catch(Exception e){toast("Не удалось показать QR: "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage()));}
    }
    private void openSystemHotspot(){
        if(ProxyService.hotspotOn || ProxyService.hotspotPending) {
            send(ProxyService.HOTSPOT_OFF);
            toast("Локальная сеть отключается. Включите системную точку доступа и подключите устройства заново.");
        }
        try{startActivity(new Intent("android.settings.TETHER_SETTINGS"));}catch(Exception e){openSettings(Settings.ACTION_WIRELESS_SETTINGS);}
    }
    private void probeInternet(){
        if(!ProxyService.running || probing){toast("Сначала запустите прокси");return;}
        probing=true;render();
        int attempt=++probeGeneration;
        int number=ProxyService.activePort;boolean auth=ProxyService.activeAuth;
        String login=ProxyService.activeUser,secret=ProxyService.activePassword;
        new Thread(()->{
            String message;
            try{message=ProxyProbe.checkAll(number,auth,login,secret,phase->{if(attempt!=probeGeneration || !ProxyService.running)throw new java.util.concurrent.CancellationException("Прокси остановлен");ProxyService.diagnostic(phase);runOnUiThread(()->{if(attempt==probeGeneration){probePhase=phase;if(!isDestroyed())render();}});});}
            catch(Exception e){message="Проверка через VPN-сервер не прошла:\n"+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage())+"\n\nОткройте журнал: там есть DNS, доступность порта и обращения к серверу. Прямого выхода в обход прокси при этой проверке нет.";}
            final String result=!ProxyService.running?"Проверка отменена: прокси остановлен.":message;
            runOnUiThread(()->{if(attempt!=probeGeneration)return;probing=false;if(isFinishing() || isDestroyed())return;render();new SheetBuilder(this).setTitle("Проверка интернета").setMessage(result).setPositiveButton("Закрыть",null).show();});
        },"proxy-probe").start();
    }
    private void openSettings(String action){try{startActivity(new Intent(action));}catch(Exception e){try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}catch(Exception ignored){toast("Откройте настройки Android вручную");}}}
    private void loadServers(){selectedServer=Math.max(0,Math.min(prefs.getInt("selected",0),profiles.length()-1));showServer();}
    private void setSpinner(Spinner target,List<String> labels){
        ArrayAdapter<String> adapter=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,labels){
            private TextView row(int position,boolean dropdown){
                TextView v=text(getItem(position),15,INK);
                v.setGravity(Gravity.CENTER_VERTICAL);v.setIncludeFontPadding(true);v.setSingleLine(false);
                v.setPadding(dp(12),dp(10),dp(12),dp(10));v.setMinHeight(dp(52));
                v.setLayoutParams(dropdown?new android.widget.AbsListView.LayoutParams(-1,-2):new ViewGroup.LayoutParams(-1,-2));
                if(dropdown)v.setBackgroundColor(CARD);return v;
            }
            @Override public View getView(int position,View convert,ViewGroup parent){return row(position,false);}
            @Override public View getDropDownView(int position,View convert,ViewGroup parent){return row(position,true);}
        };target.setAdapter(adapter);
    }
    private void chooseRoute(boolean udp){
        if(ProxyService.running || ProxyService.starting)return;
        if(profiles.length()==0){importDialog();return;}
        int selected=udp?ProxyRoutes.find(profiles,prefs.getString(ProxyRoutes.UDP_PROFILE,"")):selectedServer;
        JSONArray snapshot=profiles;
        serverPicker=ServerPicker.show(this,snapshot,selected,udp?"Локация UDP":"Локация TCP",udp,index->{
            if(ProxyService.running || ProxyService.starting){
                toast("Остановите прокси перед сменой локации");
                return;
            }
            if(profiles!=snapshot){toast("Список локаций изменился. Откройте его заново.");return;}
            if(udp){
                if(index<0)prefs.edit().remove(ProxyRoutes.UDP_PROFILE).apply();
                else prefs.edit().putString(ProxyRoutes.UDP_PROFILE,profiles.optJSONObject(index).optString("link")).apply();
            }else{
                selectedServer=index;
                prefs.edit().putInt("selected",index).apply();
            }
            showServer();
        },indices->deleteLocations(snapshot,indices));
    }

    private boolean deleteLocations(JSONArray snapshot,Set<Integer> indices){
        if(ProxyService.running || ProxyService.starting){
            toast("Остановите прокси перед удалением локаций");
            return false;
        }
        if(profiles!=snapshot){
            toast("Список локаций изменился. Откройте его заново.");
            return false;
        }
        JSONArray kept=new JSONArray();
        int beforeSelected=0;
        for(int i=0;i<profiles.length();i++){
            if(indices.contains(i))continue;
            if(i<selectedServer)beforeSelected++;
            kept.put(profiles.opt(i));
        }
        int removed=profiles.length()-kept.length();
        if(removed==0)return false;
        int nextSelected=Math.max(0,Math.min(beforeSelected,kept.length()-1));
        String udpLink=prefs.getString(ProxyRoutes.UDP_PROFILE,"");
        int udpIndex=ProxyRoutes.find(profiles,udpLink);
        SharedPreferences.Editor edit=prefs.edit().putString("profiles",kept.toString()).putInt("selected",nextSelected);
        if(kept.length()==0 || (indices.contains(udpIndex) && ProxyRoutes.find(kept,udpLink)<0)){
            edit.remove(ProxyRoutes.UDP_PROFILE);
        }
        profiles=kept;
        edit.apply();
        loadServers();
        render();
        toast("Локаций удалено: "+removed);
        return true;
    }

    private void fold(LinearLayout target,String key,String label,boolean initiallyOpen){
        Button header=button("",false);header.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        boolean open=collapsedSections.containsKey(key)?!collapsedSections.get(key):initiallyOpen;
        target.setVisibility(open?View.VISIBLE:View.GONE);header.setText(label);
        header.setCompoundDrawablePadding(dp(8));
        header.setCompoundDrawablesRelativeWithIntrinsicBounds(null,null,new ActionIcon(this,open?ActionIcon.Kind.DOWN:ActionIcon.Kind.NEXT,MUTED),null);
        LinearLayout parent=(LinearLayout)target.getParent();LinearLayout.LayoutParams foldLp=new LinearLayout.LayoutParams(-1,dp(48));foldLp.topMargin=dp(8);foldLp.bottomMargin=dp(6);parent.addView(header,parent.indexOfChild(target),foldLp);
        header.setOnClickListener(v->{boolean next=target.getVisibility()!=View.VISIBLE;collapsedSections.put(key,!next);target.setVisibility(next?View.VISIBLE:View.GONE);header.setCompoundDrawablesRelativeWithIntrinsicBounds(null,null,new ActionIcon(this,next?ActionIcon.Kind.DOWN:ActionIcon.Kind.NEXT,MUTED),null);if(next&&android.animation.ValueAnimator.areAnimatorsEnabled()){target.setAlpha(0);target.setTranslationY(-dp(5));target.animate().alpha(1).translationY(0).setDuration(180).start();}});
    }
    private void renderInlineServers(){
        if(inlineServers==null)return;inlineServers.removeAllViews();
        Map<String,List<Integer>> groups=new LinkedHashMap<>();
        for(int i=0;i<profiles.length();i++){JSONObject p=profiles.optJSONObject(i);if(p==null)continue;String sub=p.optString("subscription","");groups.computeIfAbsent(sub,k->new ArrayList<>()).add(i);}
        int n=0;
        for(Map.Entry<String,List<Integer>> group:groups.entrySet()){
            LinearLayout rows=column();inlineServers.addView(rows);
            String label=group.getKey().isEmpty()?"Мои серверы":groups.size()==1?"Серверы":"Подписка "+(++n);
            final JSONArray snapshot=profiles;
            for(int index:group.getValue()){
                JSONObject profile=profiles.optJSONObject(index);
                boolean chosen=index==selectedServer;
                LinearLayout row=new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(10),dp(9),dp(12),dp(9));
                row.setFocusable(true);
                row.setSelected(chosen);
                GradientDrawable surface=shape(chosen?0xff403128:Color.TRANSPARENT,17);
                if(chosen)surface.setStroke(dp(1),0xffC08F61);
                row.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x33A49CFF),surface,shape(Color.WHITE,17)));
                TextView flag=text(ServerPicker.flag(profile),22,INK);
                flag.setGravity(Gravity.CENTER);
                flag.setBackground(shape(0xff14141E,12));
                row.addView(flag,new LinearLayout.LayoutParams(dp(40),dp(40)));
                LinearLayout labels=column();
                labels.setPadding(dp(11),0,dp(4),0);
                TextView country=text(ServerPicker.title(profile),16,INK);
                country.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
                labels.addView(country);
                labels.addView(text(ServerPicker.protocol(profile).replace(" / "," · "),11,chosen?ACCENT:MUTED));
                row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
                ImageView marker=new ImageView(this);
                marker.setImageDrawable(new ActionIcon(this,chosen?ActionIcon.Kind.CHECK:ActionIcon.Kind.NEXT,chosen?ACCENT:MUTED));
                row.addView(marker,new LinearLayout.LayoutParams(dp(24),dp(24)));
                row.setContentDescription(country.getText()+", "+ServerPicker.protocol(profile)+(chosen?", выбран":""));
                rows.addView(row,new LinearLayout.LayoutParams(-1,-2));
                row.setOnClickListener(v->{if(ProxyService.running||ProxyService.starting){toast("Остановите прокси перед сменой локации");return;}if(profiles!=snapshot)return;selectedServer=index;prefs.edit().putInt("selected",index).apply();showServer();});
            }
            fold(rows,"servers:"+group.getKey(),label+" · "+group.getValue().size(),group.getValue().contains(selectedServer) || groups.size()==1);
        }
    }
    private void showServer(){
        if(serverDetails==null || serverChoice==null)return;
        JSONObject profile=profiles.optJSONObject(selectedServer);
        String udpLink=prefs.getString(ProxyRoutes.UDP_PROFILE,"");
        JSONObject udpProfile=profiles.optJSONObject(ProxyRoutes.find(profiles,udpLink));
        if(udpLink.isEmpty())udpServerChoice.setText("Как TCP");
        else if(udpProfile==null)udpServerChoice.setText("Выберите заново");
        else udpServerChoice.setText(ServerPicker.flag(udpProfile)+"  "+ServerPicker.title(udpProfile));
        renderInlineServers();
        if(profile==null){
            serverChoice.setText("Выбрать локацию");
            serverDetails.setText("Ссылка VLESS, Hysteria2 или HTTPS-подписка");
            return;
        }
        serverChoice.setText(ServerPicker.flag(profile)+"  "+ServerPicker.title(profile));
        JSONObject outbound=profile.optJSONObject("outbound"),tls=outbound==null?null:outbound.optJSONObject("tls");
        serverDetails.setText(ServerPicker.protocol(profile)+(tls!=null && tls.optBoolean("insecure")?"\nВнимание: проверка сертификата отключена":""));
    }
    private void refreshSavedSubscription(){
        if(refreshingSubscription || ProxyService.running || ProxyService.starting)return;
        String url=prefs.getString("subscription_url","").trim();
        if(url.isEmpty()){toast("Сначала добавьте подписку");return;}
        refreshingSubscription=true;
        updateSubscription.setText("Обновление…");
        if(android.animation.ValueAnimator.areAnimatorsEnabled()){
            android.graphics.drawable.RotateDrawable spinner=new android.graphics.drawable.RotateDrawable();
            spinner.setDrawable(new ActionIcon(this,ActionIcon.Kind.REFRESH,ACCENT));
            spinner.setFromDegrees(0);
            spinner.setToDegrees(360);
            refreshSubscription.setImageDrawable(spinner);
            refreshSpin=android.animation.ValueAnimator.ofInt(0,10000);
            refreshSpin.setInterpolator(new android.view.animation.LinearInterpolator());
            refreshSpin.setDuration(950);
            refreshSpin.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            refreshSpin.addUpdateListener(animator->spinner.setLevel((Integer)animator.getAnimatedValue()));
            refreshSpin.start();
        }
        render();
        new Thread(()->{
            try{
                SubscriptionFetcher.Result result=SubscriptionFetcher.fetch(url);
                runOnUiThread(()->finishRefresh(url,result,null));
            }catch(Exception e){
                runOnUiThread(()->finishRefresh(url,null,e));
            }
        },"subscription-refresh").start();
    }

    private void finishRefresh(String url,SubscriptionFetcher.Result result,Exception failure){
        if(isDestroyed() || isFinishing())return;
        refreshingSubscription=false;
        if(refreshSpin!=null){refreshSpin.cancel();refreshSpin=null;}
        refreshSubscription.setImageDrawable(new ActionIcon(this,ActionIcon.Kind.REFRESH,INK));
        updateSubscription.setText("Обновить");
        render();
        if(!url.equals(prefs.getString("subscription_url","")))return;
        try{
            if(failure!=null)throw failure;
            saveSubscription(result,url);
            if(result.skipped==0)toast("Подписка обновлена · серверов "+result.profiles.size());
            else showSubscriptionWarnings(result,"Подписка обновлена");
        }catch(Exception e){
            toast(ProxyService.running || ProxyService.starting
                ?"Остановите прокси перед обновлением серверов"
                :"Не удалось обновить подписку. Повторите попытку.");
        }
    }

    private int saveSubscription(SubscriptionFetcher.Result result,String url)throws Exception{
        int added=mergeProfiles(result.profiles,url,result.status);
        prefs.edit().putString(HappRouting.key(url),result.routing).apply();
        return added;
    }

    private void showSubscriptionWarnings(SubscriptionFetcher.Result result,String title){
        new SheetBuilder(this).setTitle(title)
            .setMessage("Серверов: "+result.profiles.size()+"\nПропущено: "+result.skipped+"\n\n"+String.join("\n",result.warnings))
            .setPositiveButton("Закрыть",null).show();
    }

    private void importDialog(){
        EditText input=new EditText(this);input.setHint("https://ваш-сайт/ссылка-подписки\nили vless://… / hy2://…");input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);input.setMinLines(4);input.setMaxLines(9);input.setPadding(dp(20),dp(10),dp(20),dp(10));
        LinearLayout wrap=column();wrap.setPadding(dp(20),dp(14),dp(20),dp(4));input.setBackground(shape(BG,15));input.setTextSize(15);input.setGravity(Gravity.TOP|Gravity.START);input.setTextColor(INK);input.setHintTextColor(MUTED);wrap.addView(input);
        AlertDialog dialog=new SheetBuilder(this).setTitle("Добавить подписку или сервер").setMessage("Вставьте HTTPS-ссылку подписки либо список URI. Поддерживаются текстовые и Base64-подписки VLESS/Hysteria2.").setView(wrap).setNegativeButton("Отмена",null).setPositiveButton("Импортировать",null).create();
        dialog.setOnShowListener(d->{
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                String value=input.getText().toString().trim();
                if(value.toLowerCase(Locale.ROOT).startsWith("https://")) {
                    input.setEnabled(false);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);dialog.setMessage("Загружаю список серверов по HTTPS…");
                    new Thread(()->{
                        try {
                            SubscriptionFetcher.Result result=SubscriptionFetcher.fetch(value);
                            runOnUiThread(()->{
                                if(isFinishing() || isDestroyed() || !dialog.isShowing())return;
                                try {
                                    int added=saveSubscription(result,value);
                                    dialog.dismiss();
                                    if(result.skipped>0)showSubscriptionWarnings(result,"Подписка импортирована");
                                    else toast("Добавлено серверов: "+added);
                                }
                                catch(Exception e){input.setEnabled(true);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);input.setError(e.getMessage());}
                            });
                        } catch(Exception e) {
                            runOnUiThread(()->{if(isFinishing() || isDestroyed() || !dialog.isShowing())return;input.setEnabled(true);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);dialog.setMessage("Не удалось импортировать подписку");input.setError(e.getMessage()==null?"Ошибка загрузки HTTPS-подписки":e.getMessage());});
                        }
                    },"https-subscription").start();
                } else {
                    try{if(value.toLowerCase(Locale.ROOT).startsWith("http://"))throw new IllegalArgumentException("Используйте HTTPS-ссылку подписки");int added=mergeProfiles(LinkParser.parseMany(value),null,null);dialog.dismiss();toast("Добавлено серверов: "+added);}
                    catch(Exception e){input.setError(e.getMessage()==null?"Проверьте ссылку":e.getMessage());}
                }
            });
        });dialog.show();
    }
    private int mergeProfiles(List<JSONObject> parsed,String source,SubscriptionStatus subscription) throws Exception {
        if(ProxyService.running || ProxyService.starting)throw new IllegalArgumentException("Остановите прокси перед обновлением серверов");
        int selected=Math.max(0,selectedServer);
        String previous=selected<profiles.length()?profiles.getJSONObject(selected).optString("link"):"";
        JSONArray next=new JSONArray();
        for(int i=0;i<profiles.length();i++){JSONObject old=profiles.getJSONObject(i);if(source==null || !source.equals(old.optString("subscription")))next.put(old);}
        int added=0;
        for(JSONObject item:parsed){boolean found=false;for(int i=0;i<next.length();i++)if(next.getJSONObject(i).optString("link").equals(item.getString("link")))found=true;if(!found){if(source!=null)item.put("subscription",source);next.put(item);added++;}}
        if(next.length()>500)throw new IllegalArgumentException("Можно сохранить не более 500 серверов");
        int newSelected=0;for(int i=0;i<next.length();i++)if(previous.equals(next.getJSONObject(i).optString("link")))newSelected=i;
        profiles=next;SharedPreferences.Editor edit=prefs.edit().putString("profiles",profiles.toString()).putInt("selected",newSelected);if(source!=null){
            edit.putString("subscription_url",source)
                .putString("subscription_stats",subscription.toJson().toString())
                .putLong("subscription_updated",System.currentTimeMillis());
        }
        edit.apply();loadServers();showSubscription();render();return added;
    }
    private String formatTraffic(long bytes){
        return String.format(new Locale("ru"),"%.1f ГБ",bytes/1073741824.0);
    }

    private void showSubscription(){
        subscriptionCard.setVisibility(prefs.getString("subscription_url","").isEmpty()?View.GONE:View.VISIBLE);
        if(subscriptionCard.getVisibility()==View.GONE)return;
        SubscriptionStatus status;
        try{status=SubscriptionStatus.fromJson(new JSONObject(prefs.getString("subscription_stats","{}")));}
        catch(JSONException e){status=SubscriptionStatus.parse(null,null);}
        subscriptionName.setText(status.title.isEmpty()?"Последняя подписка":status.title);
        String limit=status.limitBytes<0?"не указан":status.limitBytes==0?"без лимита":formatTraffic(status.limitBytes);
        String used=status.usedBytes<0?"расход не указан":formatTraffic(status.usedBytes);
        subscriptionTraffic.setText(used+" / "+limit);
        boolean showProgress=status.usedBytes>=0 && status.limitBytes>0;
        subscriptionProgress.setVisibility(showProgress?View.VISIBLE:View.GONE);
        if(showProgress)subscriptionProgress.setProgress((int)Math.min(1000,1000.0*status.usedBytes/status.limitBytes),android.animation.ValueAnimator.areAnimatorsEnabled());
        java.text.DateFormat expiryFormat=new java.text.SimpleDateFormat("dd.MM.yyyy",new Locale("ru"));
        if(status.expirySeconds>0){
            long expiryMillis=status.expirySeconds*1000L;
            String label=expiryMillis<=System.currentTimeMillis()?"Истекла ":"Действует до ";
            subscriptionExpiry.setText(label+expiryFormat.format(new Date(expiryMillis)));
        }else subscriptionExpiry.setText(status.expirySeconds==0?"Без срока действия":"Срок действия не указан");
        long updated=prefs.getLong("subscription_updated",0);
        java.text.DateFormat updatedFormat=new java.text.SimpleDateFormat("dd.MM.yyyy · HH:mm",new Locale("ru"));
        subscriptionUpdated.setText(updated>0?"Обновлено "+updatedFormat.format(new Date(updated)):"Обновите подписку, чтобы получить данные");
    }

    private boolean saveAndValidate(){try{
        if(profiles.length()==0)throw new IllegalArgumentException("Сначала импортируйте сервер");
        String udpLink=prefs.getString(ProxyRoutes.UDP_PROFILE,"");
        if(!udpLink.isEmpty() && ProxyRoutes.find(profiles,udpLink)<0)throw new IllegalArgumentException("Выберите UDP-локацию заново");
        int number=Integer.parseInt(port.getText().toString());
        LinkParser.engineConfig(LinkParser.parse(profiles.getJSONObject(selectedServer).getString("link")),number,user.getText().toString(),password.getText().toString(),requireAuth.isChecked());
        save();return true;
    }catch(Exception e){toast(e instanceof NumberFormatException?"Введите порт числом от 1024 до 65535":e.getMessage());return false;}}
    private void save(){if(port!=null && user!=null && password!=null){SharedPreferences.Editor e=prefs.edit().putBoolean("auth",requireAuth.isChecked()).putString("port",port.getText().toString()).putString("user",user.getText().toString()).putString("password",password.getText().toString()).putInt("selected",Math.max(0,selectedServer));if(mtprotoPort!=null)e.putString("mtproto_port",mtprotoPort.getText().toString());e.apply();}}
    private void toggleProxy(){++probeGeneration;probing=false;probePhase="";if(ProxyService.running || ProxyService.starting){send(ProxyService.STOP);return;}if(!saveAndValidate())return;notificationPermission();send(ProxyService.START);}
    private void notificationPermission(){if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED && !prefs.getBoolean("notificationAsked",false)){prefs.edit().putBoolean("notificationAsked",true).apply();requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},32);}}
    private void requestHotspot(){
        String permission=Build.VERSION.SDK_INT>=33?Manifest.permission.NEARBY_WIFI_DEVICES:Manifest.permission.ACCESS_FINE_LOCATION;
        if(checkSelfPermission(permission)!=PackageManager.PERMISSION_GRANTED){hotspotAfterPermission=true;requestPermissions(new String[]{permission},31);return;}
        notificationPermission();send(ProxyService.HOTSPOT);
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){super.onRequestPermissionsResult(code,permissions,results);if(code==31 && hotspotAfterPermission){hotspotAfterPermission=false;if(results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED)requestHotspot();else toast("Для создания Wi-Fi-сети нужно разрешение. Можно включить системную точку доступа.");}}
    private void send(String action){try{startForegroundService(new Intent(this,ProxyService.class).setAction(action));render();}catch(Exception e){toast("Не удалось запустить службу: "+e.getMessage());}}
    private static String deviceBytes(long n){if(n<1024)return n+" Б";if(n<1048576)return String.format(Locale.ROOT,"%.1f КБ",n/1024.0);if(n<1073741824)return String.format(Locale.ROOT,"%.1f МБ",n/1048576.0);return String.format(Locale.ROOT,"%.2f ГБ",n/1073741824.0);}
    private void refreshDevices(){if(!RootShare.devices.active()){toast("Включите ROOT-раздачу");return;}deviceRefreshRevision=RootShare.devices.revision();deviceRefreshUntil=SystemClock.elapsedRealtime()+10000;RootShare.refreshDevices();renderDevices();}
    private String normalizedMac(String mac){return mac==null?"":mac.trim().replace("-",":").toLowerCase(Locale.ROOT);}
    private boolean validDeviceMac(String mac){return normalizedMac(mac).matches("[0-9a-f]{2}(:[0-9a-f]{2}){5}");}
    private String deviceName(String mac){return validDeviceMac(mac)?getSharedPreferences("device_names",MODE_PRIVATE).getString(normalizedMac(mac),""):"";}
    private void editDeviceName(String mac){LinearLayout panel=column();panel.setPadding(dp(20),dp(8),dp(20),dp(8));EditText address=field(panel,"MAC-адрес",validDeviceMac(mac)?normalizedMac(mac):"",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);address.setEnabled(!validDeviceMac(mac));EditText name=field(panel,"Имя устройства",deviceName(mac),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(64)});AlertDialog dialog=new SheetBuilder(this).setTitle("Имя устройства").setView(panel).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String key=normalizedMac(address.getText().toString()),value=name.getText().toString().trim();if(!validDeviceMac(key)){address.setError("Введите MAC вида AA:BB:CC:DD:EE:FF");return;}SharedPreferences.Editor editor=getSharedPreferences("device_names",MODE_PRIVATE).edit();if(value.isEmpty())editor.remove(key);else editor.putString(key,value);editor.apply();deviceSignature="";dialog.dismiss();renderDevices();}));dialog.show();}
    private void speedPresets(LinearLayout panel,EditText down,EditText up){
        panel.addView(text("Обе скорости · Мбит/с",13,MUTED));
        panel.addView(new LimitRuler(this,"Загрузка и отдача в Мбит/с",new int[]{0,5,10,25,50,100},1,down,up),new LinearLayout.LayoutParams(-1,dp(60)));
    }
    private void quotaPresets(LinearLayout panel,EditText quota){
        panel.addView(text("Быстрый выбор · ГБ",13,MUTED));
        panel.addView(new LimitRuler(this,"Трафик в гигабайтах",new int[]{0,1,5,10,30,50},1024,quota),new LinearLayout.LayoutParams(-1,dp(60)));
    }
    private void editLimits(String mac){LinearLayout panel=column();panel.setPadding(dp(20),dp(8),dp(20),dp(8));panel.addView(text("Скорость соединения",12,ACCENT));EditText down=field(panel,"Загрузка, Мбит/с (0 — без лимита)",""+ClientLimits.down(mac),InputType.TYPE_CLASS_NUMBER);EditText up=field(panel,"Отдача, Мбит/с (0 — без лимита)",""+ClientLimits.up(mac),InputType.TYPE_CLASS_NUMBER);speedPresets(panel,down,up);gap(panel,12);panel.addView(text("Трафик и период",12,0xffFFC178));EditText quota=field(panel,"Лимит, МБ (0 — без лимита)",""+ClientLimits.quota(mac)/1048576,InputType.TYPE_CLASS_NUMBER);quotaPresets(panel,quota);Switch month=new Switch(this);month.setText("Период: месяц (выкл. — сутки)");month.setTextColor(INK);month.setChecked(ClientLimits.monthly(mac));panel.addView(month);Switch block=new Switch(this);block.setText("Заблокировать интернет");block.setTextColor(INK);block.setChecked(ClientLimits.blocked(mac));panel.addView(block);panel.addView(text("Уведомления владельцу при 80% и 100%. При исчерпании блокируется пересылаемый IPv4-трафик. IPv6 и offload могут обходить правила. Страница клиента: "+ClientLimits.portal,12,MUTED));ScrollView scroll=new ScrollView(this);scroll.addView(panel);AlertDialog dialog=new SheetBuilder(this).setTitle("Ограничения · "+(deviceName(mac).isEmpty()?mac:deviceName(mac))).setView(scroll).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{try{int a=Integer.parseInt(down.getText().toString()),b=Integer.parseInt(up.getText().toString());long q=Long.parseLong(quota.getText().toString());if(a<0||a>1000||b<0||b>1000||q<0||q>1000000)throw new IllegalArgumentException();ClientLimits.save(mac,a,b,q*1048576L,month.isChecked(),block.isChecked());RootShare.refreshDevices();deviceSignature="";dialog.dismiss();renderDevices();}catch(Exception e){toast("Введите корректные числовые лимиты");}}));dialog.show();}
    private final LinkedHashMap<String,DeviceRow> stableDevices=new LinkedHashMap<>();
    private TextView emptyDevices;
    private static void setDeviceText(TextView view,String value){if(!value.contentEquals(view.getText()))view.setText(value);}
    private final class DeviceRow {
        final RatePlot plot=new RatePlot(MainActivity.this);
        final LinearLayout item=column();
        final TextView title=text("",16,INK),state=text("",12,MUTED),address=text("",12,MUTED),traffic=text("",15,INK),speed=text("",13,ACCENT),usage=text("",12,MUTED);
        final ProgressBar quotaBar=new ProgressBar(MainActivity.this,null,android.R.attr.progressBarStyleHorizontal);
        DeviceRow(DeviceStats.Client c){
            item.setPadding(dp(16),dp(14),dp(16),dp(14));GradientDrawable surface=shape(0xff14141E,16);item.setBackground(surface);
            title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            LinearLayout top=new LinearLayout(MainActivity.this);top.setGravity(Gravity.CENTER_VERTICAL);top.addView(title,new LinearLayout.LayoutParams(0,-2,1));top.addView(state);item.addView(top);
            gap(item,5);item.addView(address);gap(item,14);
            traffic.setTypeface(Typeface.create("sans-serif-medium",0));speed.setTextColor(ACCENT);
            item.addView(text("Получено / отправлено",12,MUTED));gap(item,4);item.addView(traffic);gap(item,5);item.addView(speed);
            item.addView(plot,new LinearLayout.LayoutParams(-1,dp(64)));
            LinearLayout legend=new LinearLayout(MainActivity.this);
            legend.addView(text("↓ Приём     ",12,ACCENT));legend.addView(text("↑ Отдача",12,0xff8ac8ff));item.addView(legend);
            state.setPadding(dp(7),dp(4),dp(7),dp(4));state.setBackground(shape(CARD,9));
            if(validDeviceMac(c.mac)){
                gap(item,8);item.addView(usage);quotaBar.setMax(100);quotaBar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xffFFC178));item.addView(quotaBar,new LinearLayout.LayoutParams(-1,dp(8)));
                Button rename=button("Имя",false),limits=button("Лимиты",false);pair(item,rename,limits);
                rename.setOnClickListener(v->editDeviceName(c.mac));limits.setOnClickListener(v->editLimits(c.mac));
            }
        }
        void update(DeviceStats.Client c,boolean active){
            String alias=deviceName(c.mac);boolean live=active&&c.recent();
            setDeviceText(title,alias.isEmpty()?c.ip:alias);setDeviceText(state,live?"Активен":"Нет данных");state.setTextColor(live?ACCENT:MUTED);
            setDeviceText(address,(alias.isEmpty()?"":c.ip+" · ")+c.mac+" · "+c.state);
            setDeviceText(traffic,"↓ "+deviceBytes(c.down)+"   ↑ "+deviceBytes(c.up));
            plot.sample(active?c.downSpeed:0,active?c.upSpeed:0);setDeviceText(speed,"↓ "+deviceBytes(active?c.downSpeed:0)+"/с   ↑ "+deviceBytes(active?c.upSpeed:0)+"/с");
            if(validDeviceMac(c.mac)){
                long used=ClientLimits.usage(c.mac),limit=ClientLimits.quota(c.mac);
                setDeviceText(usage,"Расход: "+deviceBytes(used)+(limit>0?" / "+deviceBytes(limit):" · без лимита")+(ClientLimits.blocked(c.mac)||ClientLimits.exhausted(c.mac)?" · ограничен":"")+"\nСкорость ↓ "+(ClientLimits.down(c.mac)>0?ClientLimits.down(c.mac)+" Мбит/с":"∞")+"  ↑ "+(ClientLimits.up(c.mac)>0?ClientLimits.up(c.mac)+" Мбит/с":"∞"));
                quotaBar.setVisibility(limit>0?View.VISIBLE:View.GONE);quotaBar.setProgress(limit>0?(int)Math.min(100,100.0*used/limit):0);
            }
        }
    }
    private void renderDevices(){
        if(deviceRows==null||currentPage!=1)return;
        DeviceStats stats=RootShare.devices;List<DeviceStats.Client> list=stats.snapshot();boolean active=stats.active();
        if(deviceRefreshUntil!=0&&(stats.revision()!=deviceRefreshRevision||SystemClock.elapsedRealtime()>=deviceRefreshUntil||!active))deviceRefreshUntil=0;
        int count=0;for(DeviceStats.Client c:list)if(active&&c.recent())count++;
        setDeviceText(deviceSummary,(deviceRefreshUntil!=0?"Обновление списка…":!active?"ROOT-раздача выключена · последний сеанс":!stats.ready()?"Ожидание счётчиков IPv4…":"Активные: "+count+" · обнаружено: "+list.size()+" · автообновление")+"\n"+ClientLimits.status+(ClientLimits.portal.isEmpty()?"":"\nСтраница клиента: "+ClientLimits.portal));
        Set<String> current=new HashSet<>();
        for(DeviceStats.Client c:list){
            String key=c.ip+"|"+c.mac;current.add(key);DeviceRow row=stableDevices.get(key);
            if(row==null){row=new DeviceRow(c);stableDevices.put(key,row);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);deviceRows.addView(row.item,lp);}
            row.update(c,active);
        }
        Iterator<Map.Entry<String,DeviceRow>> it=stableDevices.entrySet().iterator();
        while(it.hasNext()){Map.Entry<String,DeviceRow> entry=it.next();if(!current.contains(entry.getKey())){deviceRows.removeView(entry.getValue().item);it.remove();}}
        if(emptyDevices==null){emptyDevices=text("Пока нет обнаруженных клиентов",13,MUTED);deviceRows.addView(emptyDevices,0);}
        emptyDevices.setVisibility(list.isEmpty()?View.VISIBLE:View.GONE);
    }
    private void render(){
        if(geoFilesStatus!=null&&currentPage==3){StringBuilder geo=new StringBuilder();for(String name:new String[]{"geoip","geosite"}){java.io.File f=new java.io.File(new java.io.File(getFilesDir(),"happ-geo"),name+".dat");if(geo.length()>0)geo.append("\n");geo.append(name.toUpperCase(Locale.ROOT)).append(" · ").append(f.isFile()?deviceBytes(f.length())+" · "+new java.text.SimpleDateFormat("dd.MM.yyyy HH:mm",Locale.ROOT).format(new Date(f.lastModified())):"не загружен");}setDeviceText(geoFilesStatus,geo.toString());}
        renderDevices();
        if(rootShareInfo!=null)rootShareInfo.setText(RootShare.status);
        if(state==null)return;
        if(mtQrDialog!=null && mtQrDialog.isShowing())try{if(!ProxyService.mtgRunning || !mtQrIdentity.equals(MTProtoConfig.link(chosenIp(),ProxyService.mtgPort,ProxyService.mtgSecret)))mtQrDialog.dismiss();}catch(Exception ignored){mtQrDialog.dismiss();}
        boolean active=ProxyService.running || ProxyService.starting;
        state.setText(ProxyService.running?"Прокси включён":ProxyService.starting?"Запускается…":"Прокси выключен");telegramQuick.setText(ProxyService.mtgRunning?"MTProto включён":ProxyService.mtgStarting?"Запускается…":"MTProto выключен");
        int connectionMode=PhoneVpnService.stopping?3:PhoneVpnService.running?2:(pendingPhoneVpn || PhoneVpnService.starting || vpnPermissionPending || vpnServiceRequestedAt>0)?1:0;
        syncSwitch(vpnHome,0,pendingPhoneVpn || PhoneVpnService.running || PhoneVpnService.starting || vpnPermissionPending || vpnServiceRequestedAt>0,!PhoneVpnService.stopping);syncSwitch(proxyHome,1,active,true);syncSwitch(mtHome,2,ProxyService.mtgRunning || ProxyService.mtgStarting,!ProxyService.starting);
        connectionControl.state(connectionMode);connectionControl.elapsed(PhoneVpnService.connectedSince);connectionControl.setEnabled(connectionMode!=3 && vpnHome.isEnabled());
        JSONObject selectedProfile=profiles.optJSONObject(selectedServer);
        String location=selectedProfile==null?"Добавьте сервер кнопкой +":
            ServerPicker.flag(selectedProfile)+"  "+ServerPicker.title(selectedProfile);
        connectionSubtitle.setText(connectionMode==2?"Нажмите для отключения":connectionMode==1?(ProxyService.starting?ProxyService.status:"Устанавливаем соединение"):connectionMode==3?"Завершаем соединение":!ProxyService.error.isEmpty()?ProxyService.error:PhoneVpnService.status.startsWith("Ошибка")?PhoneVpnService.status:location);
        compatibleVpn.setEnabled(!PhoneVpnService.running && !PhoneVpnService.starting && !PhoneVpnService.stopping && !pendingPhoneVpn);
        udp443.setEnabled(compatibleVpn.isEnabled());
        start.setText(active?"Выключить прокси":"Включить прокси");credentials.setVisibility(requireAuth.isChecked()?View.VISIBLE:View.GONE);
        serverChoice.setEnabled(!active);udpServerChoice.setEnabled(!active);port.setEnabled(!active);requireAuth.setEnabled(!active);user.setEnabled(!active && requireAuth.isChecked());password.setEnabled(!active && requireAuth.isChecked());importButton.setEnabled(!active && !refreshingSubscription);remove.setEnabled(!active && !refreshingSubscription && profiles.length()>0);
        if(probe!=null){probe.setEnabled(ProxyService.running && !probing);probe.setText(probing?"Проверка…":"Проверить");}
        if(refreshSubscription!=null)refreshSubscription.setEnabled(!active && !refreshingSubscription);
        if(updateSubscription!=null)updateSubscription.setEnabled(!active && !refreshingSubscription && !prefs.getString("subscription_url","").isEmpty());
        if(mtprotoToggle!=null){mtprotoToggle.setEnabled(!ProxyService.starting);mtprotoToggle.setText(ProxyService.mtgStarting?"Отменить запуск":ProxyService.mtgRunning?"Выключить MTProto":"Включить MTProto");mtprotoPort.setEnabled(!ProxyService.mtgRunning && !ProxyService.mtgStarting && !ProxyService.starting);mtprotoCopy.setEnabled(ProxyService.mtgRunning);mtprotoOpen.setEnabled(ProxyService.mtgRunning);mtprotoStatus.setText(ProxyService.mtgStatus);}
        details.setText(ProxyService.status+(ProxyService.error.isEmpty()?"":"\n"+ProxyService.error)+(probePhase.isEmpty()?"":"\n"+probePhase));
        hotspot.setText(ProxyService.hotspotPending?"Отменить":ProxyService.hotspotOn?"Выключить сеть":"Локальная сеть");hotspotDetails.setText(ProxyService.hotspotInfo);showAddress();
    }
    private void refreshAddresses(){
        ArrayList<String> found=new ArrayList<>(), labels=new ArrayList<>();
        try{Enumeration<NetworkInterface> interfaces=NetworkInterface.getNetworkInterfaces();while(interfaces!=null && interfaces.hasMoreElements()){
            NetworkInterface n=interfaces.nextElement();String name=n.getName();if(!n.isUp() || n.isLoopback() || n.isPointToPoint() || name.matches("(?i)(tun|wg|rmnet|ccmni|pdp|wwan).*"))continue;
            Enumeration<InetAddress> addrs=n.getInetAddresses();while(addrs.hasMoreElements()){InetAddress ip=addrs.nextElement();if(ip instanceof Inet4Address && (ip.isSiteLocalAddress() || ip.isLinkLocalAddress())){found.add(ip.getHostAddress());labels.add(ip.getHostAddress()+" · "+name);}}
        }}catch(Exception ignored){}
        String signature=labels.toString();if(signature.equals(ipSignature))return;
        String selected=addresses.getSelectedItemPosition()>=0 && addresses.getSelectedItemPosition()<ips.size()?ips.get(addresses.getSelectedItemPosition()):"";
        ips=found;ipSignature=signature;if(labels.isEmpty())labels.add("Нет адреса Wi-Fi / локальной сети");setSpinner(addresses,labels);if(found.contains(selected))addresses.setSelection(found.indexOf(selected));showAddress();
    }
    private String chosenIp(){int i=addresses.getSelectedItemPosition();return i>=0 && i<ips.size()?ips.get(i):"";}
    private void showAddress(){if(addressText==null || addresses==null)return;String ip=chosenIp();String number=ProxyService.running?String.valueOf(ProxyService.activePort):port==null?prefs.getString("port","10808"):port.getText().toString();addressText.setText(ip.isEmpty()?"Нет адреса сети":ip+":"+number);
        if(ddnsInfo!=null)ddnsInfo.setText(ProxyService.ddnsStatus);
        if(ddnsPacAddress!=null){String domain=domainPacUrl();ddnsPacAddress.setText(domain.isEmpty()?"":domain);ddnsPacAddress.setVisibility(domain.isEmpty()?View.GONE:View.VISIBLE);ddnsPacCopy.setVisibility(domain.isEmpty()?View.GONE:View.VISIBLE);}
        if(pacAddress!=null){String url=pacUrl();pacAddress.setText(url.isEmpty()?"Запустите прокси и выберите локальный IP":url);
            pacCopy.setEnabled(!url.isEmpty());pacHint.setText(ProxyService.running && ProxyService.activeAuth?"PAC не содержит пароль. Клиент должен поддерживать авторизацию HTTP-прокси.":"Вставьте адрес в поле автоматической конфигурации прокси.");
        }}
    private String domainPacUrl(){String name=ProxyService.ddnsReadyDomain;return ProxyService.running && ProxyService.pacPort==10810 && prefs.getBoolean(CloudflareDdns.ENABLED,false) && !name.isEmpty()?"http://"+name+":10810/proxy.pac":"";}
    private String pacUrl(){String ip=chosenIp();int p=ProxyService.pacPort;return ProxyService.running && p>0 && !ip.isEmpty()?"http://"+ip+":"+p+"/proxy.pac":"";}
    private void copyConnection(){
        String ip=chosenIp();if(ip.isEmpty()){toast("Сначала включите Wi-Fi-раздачу или подключитесь к локальной сети");return;}
        if(!ProxyService.running){toast("Сначала запустите прокси");return;}
        String value="Прокси: HTTP / SOCKS5\nАдрес: "+ip+"\nПорт: "+ProxyService.activePort+(ProxyService.activeAuth?"\nЛогин: "+ProxyService.activeUser+"\nПароль: "+ProxyService.activePassword:"\nАвторизация: без логина и пароля")+"\nПодключитесь к той же Wi-Fi / локальной сети.";
        ClipboardManager c=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);ClipData clip=ClipData.newPlainText("Данные прокси",value);
        if(Build.VERSION.SDK_INT>=33){PersistableBundle extras=new PersistableBundle();extras.putBoolean("android.content.extra.IS_SENSITIVE",true);clip.getDescription().setExtras(extras);}c.setPrimaryClip(clip);toast("Данные подключения скопированы");
    }
    private static final long RELEASE_INTERVAL = 20 * 60 * 1000L;
    private final Runnable releasePoll = new Runnable() {
        @Override public void run() {
            checkRelease(false);
            handler.postDelayed(this, RELEASE_INTERVAL);
        }
    };
    private int releaseRequest;
    private ReleaseCheck pendingRelease;
    private String dismissedRelease = "";

    @Override protected void onStart() {
        super.onStart();
        apkUpdate.resume();
        handler.removeCallbacks(releasePoll);
        releasePoll.run();
    }

    @Override protected void onStop() {
        apkUpdate.pause();
        handler.removeCallbacks(releasePoll);
        ++releaseRequest;
        pendingRelease = null;
        super.onStop();
    }

    private void checkRelease(boolean manual) {
        if (apkUpdate.hasDownload()) {
            if (manual) apkUpdate.reopen();
            return;
        }
        final int request = ++releaseRequest;
        new Thread(() -> {
            try {
                ReleaseCheck release = ReleaseCheck.latest(getApplicationContext());
                runOnUiThread(() -> {
                    if (request != releaseRequest || isFinishing() || isDestroyed()) return;
                    if (manual) dismissedRelease = "";
                    pendingRelease = release;
                    if (release != null) showPendingRelease();
                    else if (manual) toast("Для вашей версии нового APK нет");
                });
            } catch (Exception e) {
                if (manual) runOnUiThread(() -> {
                    if (request == releaseRequest && !isDestroyed() && !isFinishing()) toast(e.getLocalizedMessage());
                });
            }
        }, "github-release-check").start();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) showPendingRelease();
    }

    private void showPendingRelease() {
        ReleaseCheck release = pendingRelease;
        if (release == null || !hasWindowFocus() || isFinishing() || isDestroyed()) return;
        pendingRelease = null;
        if (apkUpdate.hasDownload() || release.version.equals(dismissedRelease)) return;
        dismissedRelease = release.version;
        updateSheet(release, "Доступна новая версия", -2, "Скачать", () -> apkUpdate.start(release), null, true);
    }

    private ApkUpdate apkUpdate;
    private Dialog updateDialog;
    private Button updateCheck, updateAction, updateCancel;
    private TextView updateTitle, updateStatus;
    private ProgressBar updateProgress;

    void closeUpdate() {
        if (updateDialog != null) updateDialog.dismiss();
        updateCheck.setText("Проверить");
    }

    private void createUpdateSheet() {
        Dialog sheet = new Dialog(this);
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView scroll = new ScrollView(this);
        LinearLayout panel = column();
        panel.setPadding(dp(24), dp(24), dp(24), dp(18));
        panel.setBackground(shape(CARD, 26));
        scroll.addView(panel);
        View grip=new View(this);grip.setBackground(shape(0xff49626A,3));
        LinearLayout.LayoutParams gripParams=new LinearLayout.LayoutParams(dp(40),dp(4));gripParams.gravity=Gravity.CENTER_HORIZONTAL;
        panel.addView(grip,gripParams);gap(panel,18);
        updateTitle = text("", 23, INK);
        updateTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        panel.addView(updateTitle);
        gap(panel, 12);
        updateStatus = text("", 16, MUTED);
        panel.addView(updateStatus);
        updateProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        updateProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        updateProgress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        updateProgress.setMax(100);
        panel.addView(updateProgress, new LinearLayout.LayoutParams(-1, dp(30)));
        gap(panel, 8);
        Button hide = button("Позже", false);
        hide.setOnClickListener(v -> sheet.cancel());
        updateAction = button("", true);
        pair(panel, hide, updateAction);
        updateCancel = button("Отменить загрузку", false);
        addButton(panel, updateCancel);
        sheet.setContentView(scroll);
        sheet.setCanceledOnTouchOutside(true);
        sheet.setOnCancelListener(d -> apkUpdate.hide());
        sheet.setOnDismissListener(d -> { if (updateDialog == sheet) updateDialog = null; });
        Window window = sheet.getWindow();
        window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.BOTTOM);
        window.setDimAmount(.55f);
        window.setWindowAnimations(0);
        scroll.setAlpha(0f);
        sheet.setOnShowListener(d -> scroll.post(() -> {
            scroll.setTranslationY(scroll.getHeight() + dp(18));
            scroll.setAlpha(1f);
            scroll.animate().translationY(0f).setDuration(290)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
        }));
        WindowManager.LayoutParams params = window.getAttributes();
        params.y = dp(14);
        params.width = Math.min(dp(520), getResources().getDisplayMetrics().widthPixels - dp(24));
        params.height = WindowManager.LayoutParams.WRAP_CONTENT;
        window.setAttributes(params);
        updateDialog = sheet;
    }

    void updateSheet(ReleaseCheck release, String status, int progress, String label,
                     Runnable action, Runnable cancel, boolean visible) {
        if (cancel != null) updateCheck.setText(progress == 100 && action != null
            ? "Открыть установку" : "Открыть загрузку");
        if (!visible || isFinishing() || isDestroyed()) return;
        if (updateDialog == null || !updateDialog.isShowing()) createUpdateSheet();
        updateTitle.setText("Колпак " + (Edition.ROOT ? "ROOT" : "Standard") + " · " + release.version);
        updateStatus.setText(status);
        updateProgress.setVisibility(progress == -2 ? View.GONE : View.VISIBLE);
        updateProgress.setIndeterminate(progress == -1);
        if (progress >= 0) updateProgress.setProgress(progress, true);
        updateAction.setVisibility(action == null ? View.GONE : View.VISIBLE);
        updateAction.setText(label);
        updateAction.setOnClickListener(action == null ? null : v -> action.run());
        updateCancel.setVisibility(cancel == null ? View.GONE : View.VISIBLE);
        updateCancel.setText(action == null ? "Отменить загрузку" : "Удалить загрузку");
        updateCancel.setOnClickListener(cancel == null ? null : v -> cancel.run());
        if (!updateDialog.isShowing()) updateDialog.show();
    }

    private void addReleaseSettings(LinearLayout page) {
        LinearLayout panel = card(page, "", "Обновления приложения");
        updateCheck = button("Проверить", false);
        panel.addView(updateCheck);
        panel.addView(text("Автоматическая проверка при открытии и каждые 20 минут.",13,MUTED));
        updateCheck.setOnClickListener(v -> checkRelease(true));
    }

    private void addAdBlockSettings(LinearLayout page) {
        LinearLayout panel = card(page, "", "Блокировка рекламы");
        Switch enabled = new Switch(this);
        enabled.setText("Реклама и трекеры");
        enabled.setTextColor(INK);
        enabled.setMinHeight(dp(48));
        enabled.setChecked(prefs.getBoolean(AdBlock.ENABLED, false));
        panel.addView(enabled);
        TextView info = text(adBlockSummary(), 13, MUTED);
        panel.addView(info);
        Button update = button("Обновить список", false);
        Button allow = button("Исключения", false);
        pair(panel, update, allow);
        Runnable download = () -> {
            boolean first = prefs.getInt("adblock_count", 0) == 0;
            update.setEnabled(false);
            enabled.setEnabled(false);
            info.setText("Скачивание списка…");
            new Thread(() -> {
                try {
                    int count = AdBlock.update(getApplicationContext());
                    prefs.edit().putInt("adblock_count", count).apply();
                    runOnUiThread(() -> {
                        if (isDestroyed()) return;
                        if (first && enabled.isChecked()) prefs.edit().putBoolean(AdBlock.ENABLED, true).apply();
                        info.setText(adBlockSummary());
                        toast("Список обновлён. Правила применятся при подключении.");
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        if (isDestroyed()) return;
                        if (first) enabled.setChecked(false);
                        info.setText(adBlockSummary());
                        toast("Ошибка скачивания: " + e.getMessage());
                    });
                } finally {
                    runOnUiThread(() -> { if (!isDestroyed()) { update.setEnabled(true); enabled.setEnabled(true); } });
                }
            }, "adblock-update").start();
        };
        update.setOnClickListener(v -> download.run());
        enabled.setOnCheckedChangeListener((v, on) -> {
            if (on && prefs.getInt("adblock_count", 0) == 0) download.run();
            else prefs.edit().putBoolean(AdBlock.ENABLED, on).apply();
        });
        allow.setOnClickListener(v -> {
            LinearLayout body = column();
            body.setPadding(dp(20),dp(8),dp(20),0);
            Set<String> saved = new TreeSet<>(prefs.getStringSet(AdBlock.ALLOW, Collections.emptySet()));
            EditText input = field(body, "По одному домену в строке", android.text.TextUtils.join("\n", saved),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            input.setSingleLine(false);
            AlertDialog dialog = new SheetBuilder(this).setTitle("Исключения с поддоменами").setView(body)
                .setNegativeButton("Отмена", null).setPositiveButton("Сохранить", null).create();
            dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
                Set<String> domains = new TreeSet<>();
                for (String token : input.getText().toString().trim().split("[,;\\s]+")) {
                    if (token.isEmpty()) continue;
                    String domain = AdBlock.host(token.startsWith("*.") ? token.substring(2) : token);
                    if (domain.isEmpty()) { input.setError("Проверьте домен: " + token); return; }
                    domains.add(domain);
                }
                prefs.edit().putStringSet(AdBlock.ALLOW, domains).apply();
                dialog.dismiss();
            }));
            dialog.show();
        });
    }

    private String adBlockSummary() {
        int count = prefs.getInt("adblock_count", 0);
        return "Peter Lowe · uBlock Origin" + (count > 0 ? " · доменов: " + count : "") +
            "\nИзменения применяются при следующем подключении.";
    }

    private void toast(String value){Toast.makeText(this,value==null?"Ошибка":value,Toast.LENGTH_LONG).show();}
    private boolean setRecentsVisibility(boolean visible) {
        ActivityManager manager=getSystemService(ActivityManager.class);
        if(manager==null)return false;
        for(ActivityManager.AppTask task:manager.getAppTasks()){
            ActivityManager.RecentTaskInfo info=task.getTaskInfo();
            if(info==null)continue;
            int id=Build.VERSION.SDK_INT>=29?info.taskId:info.id;
            if(id==getTaskId()){
                task.setExcludeFromRecents(!visible);
                return true;
            }
        }
        return false;
    }

    private void hideFromRecents() {
        try{
            save();
            if(setRecentsVisibility(false)){
                if(moveTaskToBack(true))return;
                setRecentsVisibility(true);
            }
        }catch(RuntimeException e){
            try{setRecentsVisibility(true);}catch(RuntimeException ignored){}
        }
        toast("Не удалось скрыть карточку. Сверните приложение кнопкой «Домой».");
    }

    @Override protected void onResume(){super.onResume();try{setRecentsVisibility(true);}catch(RuntimeException ignored){}if(connectionControl!=null)connectionControl.foreground(currentPage==0);handler.removeCallbacks(refresh);handler.post(refresh);}
    @Override protected void onDestroy(){if(detail!=null)detail.dismiss();if(refreshSpin!=null)refreshSpin.cancel();if(updateDialog!=null)updateDialog.dismiss();if(shizukuNetwork!=null)shizukuNetwork.close();if(mtQrDialog!=null)mtQrDialog.dismiss();if(serverPicker!=null)serverPicker.dismiss();if(journalDialog!=null)journalDialog.dismiss();super.onDestroy();}
    @Override protected void onPause(){for(DisclosureView panel:disclosures)panel.finish();vpnHome.finish();proxyHome.finish();mtHome.finish();if(bottomNavigation!=null)bottomNavigation.finish();for(NavigationItem item:navigation)item.finish();++transitionGeneration;for(int i=0;i<pages.size();i++){LinearLayout page=pages.get(i);page.animate().cancel();page.animate().withEndAction(null);page.setAlpha(1);page.setTranslationX(0);page.setScaleX(1);page.setScaleY(1);page.setVisibility(i==currentPage?View.VISIBLE:View.GONE);}if(connectionControl!=null)connectionControl.foreground(false);save();handler.removeCallbacks(refresh);super.onPause();}
}
