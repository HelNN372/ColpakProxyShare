package ru.colpak.share;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.Button;

public final class MotionButton extends Button {
    private final Paint paint=new Paint(3);private final Path clip=new Path();private float sheen=-1;private ValueAnimator light;
    public MotionButton(Context c){super(c);}
    @Override public boolean onTouchEvent(MotionEvent e){
        if(ValueAnimator.areAnimatorsEnabled()){
            int action=e.getActionMasked();if(action==MotionEvent.ACTION_DOWN)animate().scaleX(.965f).scaleY(.965f).translationY(getResources().getDisplayMetrics().density).setDuration(90).start();
            if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL)animate().scaleX(1).scaleY(1).translationY(0).setDuration(300).setInterpolator(new android.view.animation.OvershootInterpolator(1.4f)).start();
        }return super.onTouchEvent(e);
    }
    @Override public boolean performClick(){
        if(isEnabled()){performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);if(ValueAnimator.areAnimatorsEnabled()){if(light!=null)light.cancel();light=ValueAnimator.ofFloat(0,1);light.setDuration(480);light.addUpdateListener(a->{sheen=(float)a.getAnimatedValue();invalidate();});light.start();}}
        return super.performClick();
    }
    @Override protected void onDraw(Canvas c){super.onDraw(c);if(sheen<0 || sheen>=1)return;
        c.save();float radius=16*getResources().getDisplayMetrics().density;clip.reset();clip.addRoundRect(0,0,getWidth(),getHeight(),radius,radius,Path.Direction.CW);c.clipPath(clip);
        float x=(-.4f+1.8f*sheen)*getWidth(),width=getWidth()*.35f;paint.setShader(new LinearGradient(x-width,0,x+width,getHeight(),new int[]{0x00ffffff,0x24ffffff,0x00ffffff},null,Shader.TileMode.CLAMP));c.drawRect(x-width,0,x+width,getHeight(),paint);paint.setShader(null);c.restore();
    }
    @Override protected void onDetachedFromWindow(){if(light!=null)light.cancel();animate().cancel();setScaleX(1);setScaleY(1);setTranslationY(0);super.onDetachedFromWindow();}
}
