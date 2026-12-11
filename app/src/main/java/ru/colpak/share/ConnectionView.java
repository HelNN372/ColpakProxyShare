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
    private long startedAt;
    public void elapsed(long value){if(startedAt!=value)startedAt=value;invalidate();}
    private boolean foreground=true;
    public ConnectionView(Context c){super(c);setClickable(true);setFocusable(true);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);}
    public void state(int value){if(mode==value)return;mode=value;setContentDescription(value==2?"Выключить VPN на телефоне":value==1?"Отменить запуск VPN":value==3?"VPN выключается":"Включить VPN на телефоне");updateAnimation();invalidate();}
    public void foreground(boolean value){foreground=value;updateAnimation();}
    private void updateAnimation(){
        if(pulse!=null){pulse.cancel();pulse=null;}
        phase=0;
        if(foreground && isAttachedToWindow() && mode>=0 && ValueAnimator.areAnimatorsEnabled()){
            pulse=ValueAnimator.ofFloat(0,1);pulse.setDuration(mode==1||mode==3?1200:mode==2?3000:6500);pulse.setInterpolator(new android.view.animation.LinearInterpolator());pulse.setRepeatCount(ValueAnimator.INFINITE);pulse.addUpdateListener(a->{phase=(float)a.getAnimatedValue();invalidate();});pulse.start();
        }invalidate();
    }
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();updateAnimation();}
    @Override protected void onDetachedFromWindow(){if(pulse!=null)pulse.cancel();pulse=null;super.onDetachedFromWindow();}
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(info);info.setClassName("android.widget.Button");}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);float x=getWidth()/2f,y=getHeight()/2f,s=Math.min(getWidth(),getHeight())/2f;
        if(s<=0)return;
        int accent=mode==2?0xffA0F0D1:mode==1||mode==3?0xffd7bf84:0xff789E96;
        p.setShader(null);p.setAlpha(255);p.setStyle(Paint.Style.FILL);
        p.setColor(mode==2?0xff23443E:0xff1B222B);c.drawCircle(x,y,s*.76f,p);
        p.setColor(mode==2?0xff19342F:0xff121820);c.drawCircle(x,y,s*.64f,p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(s*.022f);p.setColor(mode==2?0xff568E78:0xff35475A);c.drawCircle(x,y,s*.76f,p);
        p.setStrokeWidth(s*.012f);p.setColor(0xff35475A);c.drawCircle(x,y,s*.90f,p);
        double angle=phase*Math.PI*2-Math.PI/2;float ox=x+(float)Math.cos(angle)*s*.90f,oy=y+(float)Math.sin(angle)*s*.90f;
        p.setStyle(Paint.Style.FILL);p.setColor(accent);p.setAlpha(35);c.drawCircle(ox,oy,s*.085f,p);p.setAlpha(95);c.drawCircle(ox,oy,s*.055f,p);p.setAlpha(255);c.drawCircle(ox,oy,s*.032f,p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(s*.075f);p.setColor(accent);
        float cy=y-s*.23f,a=s*.18f;r.set(x-a,cy-a,x+a,cy+a);c.drawArc(r,-48,276,false,p);c.drawLine(x,cy-s*.25f,x,cy-s*.02f,p);
        p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));p.setTextSize(s*.105f);c.drawText(mode==2?"ПОДКЛЮЧЁН":mode==1?"ПОДКЛЮЧЕНИЕ":mode==3?"ОТКЛЮЧЕНИЕ":"ВЫКЛЮЧЕН",x,y+s*.10f,p);
        if(mode==2&&startedAt>0){long sec=Math.max(0,(android.os.SystemClock.elapsedRealtime()-startedAt)/1000);String time=String.format(java.util.Locale.ROOT,"%02d:%02d:%02d",sec/3600,(sec/60)%60,sec%60);p.setColor(0xffF1F5FF);p.setTextSize(s*.19f);c.drawText(time,x,y+s*.35f,p);}
    }
}
