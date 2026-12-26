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
        if(foreground && isAttachedToWindow() && mode>0 && ValueAnimator.areAnimatorsEnabled()){
            pulse=ValueAnimator.ofFloat(0,1);pulse.setDuration(mode==1||mode==3?1200:3600);pulse.setInterpolator(new android.view.animation.LinearInterpolator());pulse.setRepeatCount(ValueAnimator.INFINITE);pulse.addUpdateListener(a->{phase=(float)a.getAnimatedValue();invalidate();});pulse.start();
        }invalidate();
    }
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();updateAnimation();}
    @Override protected void onDetachedFromWindow(){if(pulse!=null)pulse.cancel();pulse=null;super.onDetachedFromWindow();}
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(info);info.setClassName("android.widget.Button");}
    private Shader face, halo;
    private final Typeface medium=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private long shownSecond=-1;
    private String clock="";

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
        float radius=Math.min(w,h)*.5f;
        if(radius<=0)return;
        face=new LinearGradient(w*.3f,h*.12f,w*.7f,h*.88f,
            new int[]{0xff218978,0xff11645D,0xff0C343B},null,Shader.TileMode.CLAMP);
        halo=new RadialGradient(w*.5f,h*.5f,radius,
            new int[]{0xAA34E4CE,0x664FE5CE,0x004FE5CE},new float[]{0,.63f,1},Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas canvas){
        float x=getWidth()*.5f,y=getHeight()*.5f,s=Math.min(x,y);
        if(s<=0)return;
        boolean on=mode==2, busy=mode==1 || mode==3;
        float wave=(float)(.5-.5*Math.cos(phase*Math.PI*2));
        if(isPressed())s*=.96f;
        p.setStyle(Paint.Style.FILL);
        p.setShader(halo);
        p.setAlpha(on?(int)(160+85*wave):busy?130:50);
        canvas.drawCircle(x,y,s,p);
        p.setShader(null);
        p.setColor(on?0x5532A393:0xff152D34);
        canvas.drawCircle(x,y,.81f*s,p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(.009f*s);
        p.setColor(on?0x8874EFD6:0x55499094);
        canvas.drawCircle(x,y,.866f*s,p);
        canvas.save();
        canvas.rotate(-90,x,y);
        p.setStrokeCap(Paint.Cap.ROUND);
        for(int i=0;i<60;i++){
            boolean major=i%5==0;
            p.setColor(on?0xff72ECD0:0xff70959D);
            p.setAlpha(major?185:68);
            p.setStrokeWidth(s*(major?.019f:.011f));
            canvas.drawLine(x+.903f*s,y,x+(major?.969f:.935f)*s,y,p);
            canvas.rotate(6,x,y);
        }
        canvas.restore();
        if(on){
            double angle=2*Math.PI*((android.os.SystemClock.elapsedRealtime()-startedAt)/1000L%60)/60;
            p.setStyle(Paint.Style.FILL);p.setColor(0xffA2FFE8);
            canvas.drawCircle(x+s*.93f*(float)Math.sin(angle),y-s*.93f*(float)Math.cos(angle),s*.032f,p);
            p.setStyle(Paint.Style.STROKE);
        }
        p.setStrokeCap(Paint.Cap.ROUND);
        if(busy){
            p.setColor(0xff72ECD0);
            p.setStrokeWidth(.029f*s);
            r.set(x-.81f*s,y-.81f*s,x+.81f*s,y+.81f*s);
            canvas.drawArc(r,phase*360-90,92+wave*96,false,p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xff101E26);
        if(on)p.setShader(face);
        canvas.drawCircle(x,y,.72f*s,p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(on?0x66FFFFFF:0xff285054);
        p.setStrokeWidth(.014f*s);
        canvas.drawCircle(x,y,.72f*s,p);
        float cy=y-(on?.24f:.12f)*s,a=s*(on?.16f:.21f);
        p.setColor(on?Color.WHITE:0xff83F4DA);
        p.setStrokeWidth(.047f*s);
        r.set(x-a,cy-a,x+a,cy+a);
        canvas.drawArc(r,-48,276,false,p);
        canvas.drawLine(x,cy-1.17f*a,x,cy-.04f*a,p);
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(medium);
        p.setTextSize(s*.112f);
        String label=on?"Подключено":mode==1?"Подключение":mode==3?"Отключение":"Подключить";
        canvas.drawText(label,x,y+s*(on?.095f:.32f),p);
        if(on && startedAt>0){
            long second=Math.max(0,(android.os.SystemClock.elapsedRealtime()-startedAt)/1000);
            if(second!=shownSecond){
                shownSecond=second;
                clock=String.format(java.util.Locale.ROOT,"%02d:%02d:%02d",second/3600,(second/60)%60,second%60);
            }
            p.setTextSize(s*.179f);
            canvas.drawText(clock,x,y+s*.36f,p);
        }
    }
}
