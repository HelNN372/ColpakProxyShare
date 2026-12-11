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
        if(foreground && isAttachedToWindow() && (mode==1 || mode==3) && ValueAnimator.areAnimatorsEnabled()){
            pulse=ValueAnimator.ofFloat(0,1);pulse.setDuration(1100);pulse.setRepeatCount(ValueAnimator.INFINITE);pulse.addUpdateListener(a->{phase=(float)a.getAnimatedValue();invalidate();});pulse.start();
        }invalidate();
    }
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();updateAnimation();}
    @Override protected void onDetachedFromWindow(){if(pulse!=null)pulse.cancel();pulse=null;super.onDetachedFromWindow();}
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(info);info.setClassName("android.widget.Button");}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);float x=getWidth()/2f,y=getHeight()/2f,s=Math.min(getWidth(),getHeight())/2f;
        if(s<=0)return;
        int accent=mode==2?0xffA0F0D1:mode==1||mode==3?0xffd7bf84:0xffA2AFC2;
        p.setShader(null);p.setAlpha(255);p.setStyle(Paint.Style.FILL);p.setColor(mode==2?0xff23443E:0xff253246);c.drawCircle(x,y,s*.87f,p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(s*.018f);p.setColor(0xff385369);c.drawCircle(x,y,s*.97f,p);c.drawCircle(x,y,s*.92f,p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(s*.055f);p.setColor(accent);
        r.set(x-s*.78f,y-s*.78f,x+s*.78f,y+s*.78f);
        if(mode==1||mode==3)c.drawArc(r,phase*360-90,95,false,p);
        else if(mode==2){c.drawCircle(x,y,s*.78f,p);p.setColor(0x44A0F0D1);p.setStrokeWidth(s*.12f);c.drawCircle(x,y,s*.70f,p);p.setColor(accent);}
        p.setStrokeWidth(s*.065f);float a=s*.28f;r.set(x-a,y-a,x+a,y+a);c.drawArc(r,-48,276,false,p);c.drawLine(x,y-s*.37f,x,y-s*.02f,p);
    }
}
