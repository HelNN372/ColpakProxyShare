package ru.colpak.share;
import android.animation.*;
import android.content.Context;
import android.view.*;
import android.widget.*;

public final class DisclosureView extends LinearLayout {
    private final TextView header,body;private final String title;private boolean open;private ValueAnimator motion;private int generation;
    public DisclosureView(Context c,String title,String description){super(c);this.title=title;setOrientation(VERTICAL);
        float d=getResources().getDisplayMetrics().density;
        header=new TextView(c);header.setTextColor(0xffFFC178);header.setTextSize(13);header.setPadding(0,(int)(12*d),0,(int)(12*d));header.setMinHeight((int)(48*d));header.setFocusable(true);addView(header,new LayoutParams(-1,-2));
        body=new TextView(c);body.setText(description);body.setTextColor(0xffB2B1C1);body.setTextSize(13);body.setLineSpacing(3*d,1);body.setVisibility(GONE);addView(body,new LayoutParams(-1,-2));label();header.setOnClickListener(v->{header.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);expand(!open);});
    }
    private void label(){header.setText(title);header.setCompoundDrawablesRelativeWithIntrinsicBounds(null,null,new ActionIcon(getContext(),open?ActionIcon.Kind.DOWN:ActionIcon.Kind.NEXT,0xffFFC178),null);header.setContentDescription(title+(open?", свернуть":", развернуть"));header.setSelected(open);}
    private void expand(boolean value){
        int token=++generation;open=value;label();if(motion!=null)motion.cancel();
        if(!ValueAnimator.areAnimatorsEnabled() || getWidth()==0){finish();return;}
        int from=body.getVisibility()==GONE?0:body.getHeight();body.measure(MeasureSpec.makeMeasureSpec(getWidth()-getPaddingLeft()-getPaddingRight(),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));int natural=body.getMeasuredHeight(),to=open?natural:0;
        body.setVisibility(VISIBLE);LayoutParams params=(LayoutParams)body.getLayoutParams();params.height=from;body.setLayoutParams(params);
        motion=ValueAnimator.ofInt(from,to);motion.setDuration(250);motion.setInterpolator(new android.view.animation.PathInterpolator(.2f,.8f,.25f,1));motion.addUpdateListener(a->{LayoutParams lp=(LayoutParams)body.getLayoutParams();lp.height=(int)a.getAnimatedValue();body.setLayoutParams(lp);body.setAlpha(natural==0?1:Math.min(1,lp.height/(float)natural));});motion.addListener(new AnimatorListenerAdapter(){@Override public void onAnimationEnd(Animator a){if(token==generation)finish();}});motion.start();
    }
    public void finish(){++generation;if(motion!=null){motion.cancel();motion=null;}body.setAlpha(1);LayoutParams params=(LayoutParams)body.getLayoutParams();params.height=LayoutParams.WRAP_CONTENT;body.setLayoutParams(params);body.setVisibility(open?VISIBLE:GONE);}
    @Override protected void onDetachedFromWindow(){finish();super.onDetachedFromWindow();}
}
