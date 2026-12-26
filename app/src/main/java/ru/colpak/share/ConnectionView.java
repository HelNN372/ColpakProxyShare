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

    private final Typeface medium=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private long shownSecond=-1;
    private String clock="";

    private final Path[] ridges={new Path(),new Path(),new Path()};
    private final int[] rock={0xff514050,0xff292537,0xff101119};
    private Shader sky;
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){
        if(w*h==0)return;
        sky=new LinearGradient(0,0,0,h,new int[]{0xff101119,0xff342940,0xffbb6759,0xffffbf77},new float[]{0,.39f,.77f,1},Shader.TileMode.CLAMP);
        for(int i=0;i<3;i++){
            Path path=ridges[i];path.reset();path.moveTo(0,h);
            for(int k=0;k<=180;k++){
                double t=k/180.,a=t*13+i*4;
                double z=.79+.095*i-.31*Math.abs(2*t-1)+.048*Math.sin(a)+.025*Math.cos(3*a)+.007*Math.sin(13*a);
                path.lineTo((float)t*w,(float)z*h);
            }
            path.lineTo(w,h);path.close();
        }
    }
    @Override protected void onDraw(Canvas canvas){
        float x=getWidth()*.5f,y=getHeight()*.42f,s=Math.min(x*.78f,getHeight()*.416f);
        boolean on=mode==2,busy=mode==1||mode==3;
        float wave=(float)(.5-.5*Math.cos(phase*Math.PI*2));
        p.setStyle(Paint.Style.FILL);p.setShader(sky);canvas.drawPaint(p);p.setShader(null);
        p.setColor(0x88fff1dc);
        for(int i=1;i<=53;i++)canvas.drawCircle(getWidth()*((i*137)%311)/311f,getHeight()*((i*i*71)%251)/510f,s*(i%4==0?.008f:.004f),p);
        if(isPressed())s*=.96f;
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(s*.009f);
        p.setColor(0x75ffdda8);canvas.drawCircle(x,y,s*.91f,p);
        p.setColor(0x37ffdda8);canvas.drawCircle(x,y,s*(.96f+(on?.04f*wave:0)),p);
        p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(.03f*s);p.setColor(0xffffe2ab);
        r.set(x-.91f*s,y-.91f*s,x+.91f*s,y+.91f*s);
        if(busy)canvas.drawArc(r,phase*360-90,110,false,p);
        if(on)canvas.drawArc(r,-90,6*((android.os.SystemClock.elapsedRealtime()-startedAt)/1000%60),false,p);
        p.setStyle(Paint.Style.FILL);p.setColor(on?0xffffd798:0xff191924);canvas.drawCircle(x,y,.79f*s,p);
        for(int i=0;i<3;i++){p.setColor(rock[i]);canvas.drawPath(ridges[i],p);}
        p.setStyle(Paint.Style.STROKE);
        float cy=y-(on?.24f:.12f)*s,a=s*(on?.16f:.21f);
        p.setColor(on?0xff352114:0xffffcf8f);
        p.setStrokeWidth(.047f*s);
        r.set(x-a,cy-a,x+a,cy+a);
        canvas.drawArc(r,-48,276,false,p);
        canvas.drawLine(x,cy-1.17f*a,x,cy-.04f*a,p);
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(medium);
        p.setTextSize(s*.132f);
        String label=on?"Подключено":mode==1?"Подключение":mode==3?"Отключение":"Подключить";
        canvas.drawText(label,x,y+s*(on?.095f:.32f),p);
        if(on && startedAt>0){
            long second=Math.max(0,(android.os.SystemClock.elapsedRealtime()-startedAt)/1000);
            if(second!=shownSecond){
                shownSecond=second;
                clock=String.format(java.util.Locale.ROOT,"%02d:%02d:%02d",second/3600,(second/60)%60,second%60);
            }
            p.setTextSize(s*.196f);
            canvas.drawText(clock,x,y+s*.36f,p);
        }
    }
}
