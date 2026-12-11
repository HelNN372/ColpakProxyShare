package ru.colpak.share;
import android.animation.ValueAnimator;
import android.content.Context;
import android.view.*;
import android.widget.Button;
public final class MotionButton extends Button {
 public MotionButton(Context c){super(c);}
 @Override public boolean onTouchEvent(MotionEvent e){
  int a=e.getActionMasked();if(ValueAnimator.areAnimatorsEnabled() && isEnabled()){
   if(a==MotionEvent.ACTION_DOWN)animate().scaleX(.96f).scaleY(.98f).setDuration(90).start();
   else if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL)animate().scaleX(1).scaleY(1).setDuration(240).setInterpolator(new android.view.animation.OvershootInterpolator(1.1f)).start();
  }else{animate().cancel();setScaleX(1);setScaleY(1);}return super.onTouchEvent(e);
 }
 @Override public boolean performClick(){if(isEnabled())performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);return super.performClick();}
 @Override protected void onDetachedFromWindow(){animate().cancel();setScaleX(1);setScaleY(1);super.onDetachedFromWindow();}
}
