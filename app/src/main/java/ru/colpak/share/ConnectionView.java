package ru.colpak.share;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/** Vector power control, with a restrained connection pulse. */
public final class ConnectionView extends View {
    private final Paint p=new Paint(3);
    private final RectF r=new RectF();
    private ValueAnimator pulse;
    private float phase;
    private int mode=-1;
    private boolean foreground=true;
    public ConnectionView(Context c){super(c);setClickable(true);setFocusable(true);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);}
    public void state(int value){if(mode==value)return;mode=value;setContentDescription(value==2?"Выключить VPN на телефоне":value==1?"Отменить запуск VPN":value==3?"VPN выключается":"Включить VPN на телефоне");updateAnimation();invalidate();}
    public void foreground(boolean value){foreground=value;updateAnimation();}
    private void updateAnimation(){
        if(pulse!=null){pulse.cancel();pulse=null;}
        phase=0;
        if(foreground && isAttachedToWindow() && (mode==1 || mode==2) && ValueAnimator.areAnimatorsEnabled()){
            pulse=ValueAnimator.ofFloat(0,1);pulse.setDuration(mode==1?1800:3400);pulse.setRepeatCount(ValueAnimator.INFINITE);pulse.addUpdateListener(a->{phase=(float)a.getAnimatedValue();invalidate();});pulse.start();
        }invalidate();
    }
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();updateAnimation();}
    @Override protected void onDetachedFromWindow(){if(pulse!=null)pulse.cancel();pulse=null;super.onDetachedFromWindow();}
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(info);info.setClassName("android.widget.Button");}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);float x=getWidth()/2f,y=getHeight()/2f,s=Math.min(getWidth(),getHeight())/2f;
        int accent=mode==2?0xffc2b3ff:mode==1?0xffb4bcff:0xff777085;
        p.setStyle(Paint.Style.FILL);p.setShader(new RadialGradient(x,y,s,new int[]{mode==2?0x227d59d8:0x144a398c,0x00122530},null,Shader.TileMode.CLAMP));c.drawCircle(x,y,s,p);p.setShader(null);
        if(mode==2){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(s*.008f);p.setColor(0x22c2b3ff);p.setAlpha((int)(65*(1-phase)));c.drawCircle(x,y,s*(.78f+.19f*phase),p);}
        p.setAlpha(255);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(s*.008f);p.setColor(0xff363247);c.drawCircle(x,y,s*.87f,p);
        p.setStrokeCap(Paint.Cap.ROUND);p.setColor(accent);p.setStrokeWidth(s*.016f);r.set(x-s*.87f,y-s*.87f,x+s*.87f,y+s*.87f);
        c.drawArc(r,mode==1?phase*360-90:-90,mode==1?95:mode==2?360:34,false,p);
        p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(x-s,y-s,x+s,y+s,new int[]{mode==2?0xff413554:0xff313043,0xff1c1c2b},null,Shader.TileMode.CLAMP));c.drawCircle(x,y,s*.7f,p);p.setShader(null);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(s*.01f);p.setColor(mode==2?0xff796398:0xff4b455f);c.drawCircle(x,y,s*.7f,p);
        p.setColor(mode==0?0xffe3dcf4:accent);p.setStrokeWidth(s*.055f);float a=s*.26f;r.set(x-a,y-a,x+a,y+a);c.drawArc(r,-48,276,false,p);c.drawLine(x,y-s*.33f,x,y-s*.02f,p);
        p.setStyle(Paint.Style.FILL);p.setColor(0xffc2b3ff);c.drawCircle(x+s*.64f,y+s*.57f,s*.042f,p);
    }
}
