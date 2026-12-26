package ru.colpak.share;
import android.app.*;
import android.content.Context;
import android.view.*;

final class SheetBuilder extends AlertDialog.Builder {
    SheetBuilder(Context c){super(c);}
    @Override public AlertDialog create(){
        AlertDialog d=super.create();
        Window w=d.getWindow();
        if(w!=null){
            w.setGravity(Gravity.BOTTOM);
            w.setWindowAnimations(android.R.style.Animation_InputMethod);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.WRAP_CONTENT);
        }
        return d;
    }
}
