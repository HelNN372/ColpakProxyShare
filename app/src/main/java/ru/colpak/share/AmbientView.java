package ru.colpak.share;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

/** Low-frequency aurora and constellation backdrop; no bitmap allocations per frame. */
public final class AmbientView extends View {
    private final Paint paint=new Paint(3);
    private final Path path=new Path();
    private final Shader violet=new RadialGradient(0,0,1,new int[]{0x60694bb1,0x204c326e,0x004c326e},null,Shader.TileMode.CLAMP);
    private final Shader blue=new RadialGradient(0,0,1,new int[]{0x38446898,0x002e365d},null,Shader.TileMode.CLAMP);
    private ValueAnimator animator;
    private float phase;
    private boolean foreground=true;
    private long frame;
    public AmbientView(Context c){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    public void foreground(boolean value){foreground=value;update();}
    private void update(){
        if(animator!=null){animator.cancel();animator=null;}
        if(foreground && isAttachedToWindow() && ValueAnimator.areAnimatorsEnabled()){
            animator=ValueAnimator.ofFloat(phase,phase+1);animator.setDuration(26000);animator.setInterpolator(new android.view.animation.LinearInterpolator());animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.addUpdateListener(a->{phase=(float)a.getAnimatedValue();long now=SystemClock.uptimeMillis();if(now-frame>=33){frame=now;invalidate();}});animator.start();
        }invalidate();
    }
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();update();}
    @Override protected void onDetachedFromWindow(){if(animator!=null)animator.cancel();animator=null;super.onDetachedFromWindow();}
    private void glow(Canvas c,Shader shader,float x,float y,float radius){c.save();c.translate(x,y);c.scale(radius,radius);paint.setShader(shader);paint.setStyle(Paint.Style.FILL);paint.setAlpha(255);c.drawCircle(0,0,1,paint);paint.setShader(null);c.restore();}
    @Override protected void onDraw(Canvas c){
        float w=getWidth(),h=getHeight();double angle=phase*Math.PI*2;
        c.drawColor(0xff101116);
        glow(c,violet,w*(.2f+.13f*(float)Math.sin(angle)),h*.16f,w*1.08f);
        glow(c,blue,w*(.85f+.12f*(float)Math.cos(angle)),h*(.76f+.08f*(float)Math.sin(angle)),w*.95f);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(getResources().getDisplayMetrics().density*.7f);paint.setColor(0x187b6caa);
        for(int i=0;i<4;i++){float drift=(float)Math.sin(angle+i)*w*.05f;path.reset();path.moveTo(w*(.58f+i*.12f)+drift,-h*.1f);path.cubicTo(-w*.5f,h*.35f,w*1.7f,h*.62f,w*(.18f+i*.12f)-drift,h*1.15f);c.drawPath(path,paint);}
        paint.setStyle(Paint.Style.FILL);
        for(int i=0;i<24;i++){float x=((i*73+19)%101)/100f*w,y=((i*41+7)%103)/102f*h;paint.setColor(Color.argb(16+(int)(12*(1+Math.sin(angle+i*.9))),194,179,255));c.drawCircle(x,y,getResources().getDisplayMetrics().density*(i%4==0?1.3f:.7f),paint);}
    }
}
