package ru.colpak.share;

import android.app.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Build;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.*;
import java.util.*;

/** Full-height server selection with wrap-content rows instead of Spinner's fixed-height popup. */
public final class ServerPicker {
    public interface Selection { void selected(int index); }
    public interface Deletion { boolean delete(Set<Integer> indices); }
    private static final int BG=0xff101119,CARD=0xff1D1D28,INK=0xffFFF9EF,MUTED=0xffB2B1C1,ACCENT=0xffFFC178;
    public static String flag(JSONObject profile){
        String name=profile.optString("name","");
        for(int i=0;i<name.length();){int first=name.codePointAt(i),next=i+Character.charCount(first);if(first>=0x1f1e6 && first<=0x1f1ff && next<name.length()){int second=name.codePointAt(next);if(second>=0x1f1e6 && second<=0x1f1ff)return name.substring(i,next+Character.charCount(second));}i=next;}
        return "◎";
    }
    public static String title(JSONObject profile){String name=profile.optString("name","Сервер").trim(),flag=flag(profile);if(!flag.equals("◎"))name=name.replace(flag,"").trim();return name.isEmpty()?"Сервер":name;}
    public static String protocol(JSONObject profile){
        JSONObject o=profile.optJSONObject("outbound");if(o==null)return "Профиль сервера";
        String type=o.optString("type","").toUpperCase(Locale.ROOT);boolean hy2=type.equals("HYSTERIA2");
        JSONObject transport=o.optJSONObject("transport"),tls=o.optJSONObject("tls");
        return (hy2?"HYSTERIA2":type)+" / "+(hy2?"QUIC":transport==null?"TCP":transport.optString("type","tcp").toUpperCase(Locale.ROOT))+" / "+(tls==null?"БЕЗ TLS":tls.has("reality")?"REALITY":"TLS");
    }
    static String countryName(String flag){
        if(flag.equals("◎"))return "Без страны";
        int first=flag.codePointAt(0)-0x1f1e6;
        int second=flag.codePointAt(2)-0x1f1e6;
        String region=""+(char)('A'+first)+(char)('A'+second);
        return new Locale("",region).getDisplayCountry(new Locale("ru"));
    }
    private static int dp(Activity a,float size){return (int)(size*a.getResources().getDisplayMetrics().density+.5f);}
    private static TextView text(Activity a,String value,int size,int color){TextView v=new TextView(a);v.setText(value);v.setTextColor(color);v.setTextSize(size);v.setFontFeatureSettings("kern");return v;}
    private static GradientDrawable shape(Activity a,int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(a,radius));return d;}
    private static Button action(Activity activity,String label,int background,int foreground){
        Button button=new MotionButton(activity);
        button.setText(label);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setPadding(dp(activity,10),0,dp(activity,10),0);
        button.setTextColor(foreground);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33c2b3ff),shape(activity,background,14),null));
        return button;
    }

    public static Dialog show(Activity activity,JSONArray profiles,int selected,String heading,boolean matchTcp,Selection selection,Deletion deletion){
        Dialog dialog=new Dialog(activity);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root=new LinearLayout(activity);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,insets)->{if(Build.VERSION.SDK_INT>=30){android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime());v.setPadding(a.left,a.top,a.right,a.bottom);}else v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets;});
        LinearLayout header=new LinearLayout(activity);header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(dp(activity,16),dp(activity,14),dp(activity,20),dp(activity,14));
        ImageButton close=ActionIcon.button(activity,ActionIcon.Kind.BACK,"Закрыть выбор сервера");
        header.addView(close,new LinearLayout.LayoutParams(dp(activity,48),dp(activity,48)));close.setOnClickListener(v->dialog.dismiss());
        LinearLayout headings=new LinearLayout(activity);headings.setOrientation(LinearLayout.VERTICAL);headings.setPadding(dp(activity,16),0,0,0);TextView title=text(activity,heading,24,INK);title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));headings.addView(title);TextView count=text(activity,"Колпак VPN · "+profiles.length()+" серверов",12,MUTED);headings.addView(count);header.addView(headings,new LinearLayout.LayoutParams(0,-2,1));root.addView(header);
        Button select=action(activity,"Выбрать",CARD,ACCENT);
        select.setContentDescription("Выбрать локации для удаления");
        header.addView(select,new LinearLayout.LayoutParams(-2,dp(activity,48)));
        EditText search=new EditText(activity);search.setSingleLine(true);search.setTextSize(15);search.setTextColor(INK);search.setHintTextColor(MUTED);search.setHint("Поиск по стране, имени или протоколу");search.setPadding(dp(activity,16),dp(activity,12),dp(activity,16),dp(activity,12));search.setBackground(shape(activity,CARD,16));search.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);LinearLayout.LayoutParams searchLp=new LinearLayout.LayoutParams(-1,-2);searchLp.setMargins(dp(activity,20),0,dp(activity,20),dp(activity,16));root.addView(search,searchLp);
        Map<String,String> countries=new LinkedHashMap<>();
        for(int i=0;i<profiles.length();i++){
            JSONObject profile=profiles.optJSONObject(i);
            if(profile==null)continue;
            String flag=flag(profile);
            countries.put(flag,countryName(flag));
        }
        ArrayList<String> countryFlags=new ArrayList<>(countries.keySet());
        countryFlags.sort(Comparator.comparing(countries::get,java.text.Collator.getInstance(new Locale("ru"))));
        ArrayList<String> countryLabels=new ArrayList<>();
        countryLabels.add("Все локации");
        for(String flag:countryFlags)countryLabels.add(flag+"  "+countries.get(flag));
        Spinner countryFilter=new Spinner(activity,Spinner.MODE_DROPDOWN);
        countryFilter.setContentDescription("Фильтр по стране");
        ArrayAdapter<String> countryAdapter=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_item,countryLabels);
        countryAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        countryFilter.setAdapter(countryAdapter);
        countryFilter.setBackgroundTintList(ColorStateList.valueOf(ACCENT));
        LinearLayout.LayoutParams filterLp=new LinearLayout.LayoutParams(-1,dp(activity,48));
        filterLp.setMargins(dp(activity,20),0,dp(activity,20),dp(activity,10));
        if(countryFlags.size()>1)root.addView(countryFilter,filterLp);
        Button same=matchTcp?new MotionButton(activity):null;
        if(same!=null){
            same.setAllCaps(false);
            same.setText(selected<0?"✓  Та же локация, что для TCP":"Та же локация, что для TCP");
            same.setTextColor(ACCENT);
            same.setBackground(shape(activity,CARD,14));
            LinearLayout.LayoutParams sameLp=new LinearLayout.LayoutParams(-1,dp(activity,48));
            sameLp.setMargins(dp(activity,20),0,dp(activity,20),dp(activity,12));
            root.addView(same,sameLp);
            same.setOnClickListener(v->{selection.selected(-1);dialog.dismiss();});
        }
        FrameLayout body=new FrameLayout(activity);root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        ListView list=new ListView(activity);list.setClipToPadding(false);list.setPadding(dp(activity,12),0,dp(activity,12),dp(activity,12));list.setDivider(new android.graphics.drawable.ColorDrawable(0xff334254));list.setDividerHeight(dp(activity,1));list.setSelector(new android.graphics.drawable.ColorDrawable(0x22c2b3ff));body.addView(list,new FrameLayout.LayoutParams(-1,-1));
        TextView empty=text(activity,"Ничего не найдено\nПопробуйте другое название",16,MUTED);empty.setGravity(Gravity.CENTER);empty.setPadding(dp(activity,24),dp(activity,24),dp(activity,24),dp(activity,24));body.addView(empty,new FrameLayout.LayoutParams(-1,-1));list.setEmptyView(empty);
        LinearLayout actions=new LinearLayout(activity);
        actions.setPadding(dp(activity,12),dp(activity,6),dp(activity,12),dp(activity,10));
        actions.setVisibility(View.GONE);
        root.addView(actions);
        Button selectVisible=action(activity,"Выбрать видимые",CARD,ACCENT);
        Button removeSelected=action(activity,"Удалить (0)",0xff4b2935,0xffffd9e1);
        LinearLayout.LayoutParams visibleLp=new LinearLayout.LayoutParams(0,-2,1);
        visibleLp.setMarginEnd(dp(activity,8));
        actions.addView(selectVisible,visibleLp);
        actions.addView(removeSelected,new LinearLayout.LayoutParams(0,-2,1));
        Set<Integer> marked=new HashSet<>();
        ArrayList<Integer> visible=new ArrayList<>();for(int i=0;i<profiles.length();i++)visible.add(i);
        Runnable updateActions=()->{
            boolean selecting=actions.getVisibility()==View.VISIBLE;
            boolean allVisible=!visible.isEmpty() && marked.containsAll(visible);
            select.setText(selecting?"Отмена":"Выбрать");
            select.setContentDescription(selecting?"Отменить выбор":"Выбрать локации для удаления");
            if(same!=null)same.setVisibility(selecting?View.GONE:View.VISIBLE);
            count.setText(selecting?"Выбрано: "+marked.size():"Колпак VPN · "+profiles.length()+" серверов");
            selectVisible.setText(allVisible?"Снять видимые":"Выбрать видимые");
            selectVisible.setEnabled(!visible.isEmpty());
            selectVisible.setAlpha(visible.isEmpty()?.5f:1f);
            removeSelected.setText("Удалить ("+marked.size()+")");
            removeSelected.setEnabled(!marked.isEmpty());
            removeSelected.setAlpha(marked.isEmpty()?.5f:1f);
        };
        java.util.concurrent.ExecutorService probes=java.util.concurrent.Executors.newFixedThreadPool(3);
        Map<Integer,String> times=new HashMap<>();
        BaseAdapter adapter=new BaseAdapter(){
            public int getCount(){return visible.size();}public Object getItem(int position){return profiles.optJSONObject(visible.get(position));}public long getItemId(int position){return visible.get(position);}
            public View getView(int position,View convert,ViewGroup parent){
                int index=visible.get(position);JSONObject profile=profiles.optJSONObject(index);if(profile==null)profile=new JSONObject();
                boolean selecting=actions.getVisibility()==View.VISIBLE;
                boolean chosen=selecting?marked.contains(index):index==selected;
                LinearLayout row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(dp(activity,66));row.setPadding(0,dp(activity,10),dp(activity,14),dp(activity,10));row.setBackground(shape(activity,chosen?0xff403128:BG,12));
                View marker=new View(activity);marker.setBackground(shape(activity,chosen?ACCENT:Color.TRANSPARENT,4));row.addView(marker,new LinearLayout.LayoutParams(dp(activity,4),dp(activity,48)));
                TextView icon=text(activity,flag(profile),26,INK);icon.setGravity(Gravity.CENTER);icon.setBackground(shape(activity,0xff2A2937,12));LinearLayout.LayoutParams iconLp=new LinearLayout.LayoutParams(dp(activity,38),dp(activity,38));iconLp.setMargins(dp(activity,12),0,dp(activity,14),0);row.addView(icon,iconLp);
                LinearLayout labels=new LinearLayout(activity);labels.setOrientation(LinearLayout.VERTICAL);TextView name=text(activity,title(profile),17,INK);name.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));name.setSingleLine(false);name.setIncludeFontPadding(true);labels.addView(name,new LinearLayout.LayoutParams(-1,-2));TextView protocol=text(activity,protocol(profile),12,chosen?0xffFFE3B9:MUTED);protocol.setPadding(0,dp(activity,4),0,0);labels.addView(protocol,new LinearLayout.LayoutParams(-1,-2));row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
                JSONObject endpoint=profile.optJSONObject("outbound");
                if(!selecting && endpoint!=null && !endpoint.optString("type").equalsIgnoreCase("hysteria2")){
                    String host=endpoint.optString("server","");int port=endpoint.optInt("server_port",0);
                    if(!host.isEmpty()&&port>0&&port<=65535){
                        TextView measure=text(activity,times.containsKey(index)?times.get(index):"Пинг",12,ACCENT);
                        measure.setGravity(Gravity.CENTER);measure.setBackground(shape(activity,0xff322c2a,12));
                        measure.setContentDescription("Измерить TCP до "+title(profile));
                        measure.setOnClickListener(v->{
                            if("…".equals(times.get(index))||probes.isShutdown())return;
                            times.put(index,"…");measure.setText("…");
                            probes.execute(()->{
                                String result="Н/Д";
                                try(java.net.Socket sock=new java.net.Socket()){
                                    java.net.InetSocketAddress address=new java.net.InetSocketAddress(host,port);
                                    long start=System.nanoTime();sock.connect(address,3000);
                                    result=Math.max(1,(System.nanoTime()-start)/1000000)+" мс";
                                }catch(Exception ignored){}
                                String value=result;
                                activity.runOnUiThread(()->{
                                    if(dialog.isShowing()){times.put(index,value);notifyDataSetChanged();}
                                });
                            });
                        });
                        measure.setFocusable(false);
                        row.addView(measure,new LinearLayout.LayoutParams(dp(activity,62),dp(activity,46)));
                    }
                }
                ActionIcon.Kind kind=selecting?(chosen?ActionIcon.Kind.CHECKED:ActionIcon.Kind.BOX)
                    :(chosen?ActionIcon.Kind.CHECK:ActionIcon.Kind.NEXT);
                ImageView mark=new ImageView(activity);
                mark.setImageDrawable(new ActionIcon(activity,kind,chosen?ACCENT:MUTED));
                row.addView(mark,new LinearLayout.LayoutParams(dp(activity,24),dp(activity,24)));
                row.setContentDescription(title(profile)+", "+protocol(profile)+(selecting?(chosen?", отмечен для удаления":", не отмечен"):(chosen?", выбран":"")));return row;
            }
        };
        Runnable refreshSelection=()->{updateActions.run();adapter.notifyDataSetChanged();};
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent,v,position,id)->{
            int index=visible.get(position);
            if(actions.getVisibility()==View.VISIBLE){
                if(!marked.add(index))marked.remove(index);
                refreshSelection.run();
            }else{
                selection.selected(index);
                dialog.dismiss();
            }
        });
        select.setOnClickListener(v->{
            boolean selecting=actions.getVisibility()==View.VISIBLE;
            marked.clear();
            actions.setVisibility(selecting?View.GONE:View.VISIBLE);
            refreshSelection.run();
        });
        list.setOnItemLongClickListener((parent,v,position,id)->{
            actions.setVisibility(View.VISIBLE);
            marked.add(visible.get(position));
            refreshSelection.run();
            return true;
        });
        selectVisible.setOnClickListener(v->{
            if(marked.containsAll(visible))marked.removeAll(visible);
            else marked.addAll(visible);
            refreshSelection.run();
        });
        removeSelected.setOnClickListener(v->{
            Set<Integer> toDelete=new HashSet<>(marked);
            boolean includesSubscription=false;
            for(int index:toDelete){
                JSONObject profile=profiles.optJSONObject(index);
                if(profile!=null && !profile.optString("subscription").isEmpty()){
                    includesSubscription=true;
                    break;
                }
            }
            String message="Будет удалено из приложения: "+toDelete.size()+".";
            if(includesSubscription)message+=" Локации из подписки могут вернуться при её обновлении.";
            new SheetBuilder(activity).setTitle("Удалить выбранные локации?").setMessage(message)
                .setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,w)->{
                    if(deletion.delete(toDelete))dialog.dismiss();
                }).show();
        });
        Runnable filter=()->{
            String query=search.getText().toString().trim().toLowerCase(Locale.ROOT);
            int country=countryFilter.getSelectedItemPosition();
            visible.clear();
            for(int i=0;i<profiles.length();i++){
                JSONObject profile=profiles.optJSONObject(i);
                if(profile==null)continue;
                String flag=flag(profile);
                if(country>0 && !flag.equals(countryFlags.get(country-1)))continue;
                String searchable=profile.optString("name")+" "+countries.get(flag)+" "+protocol(profile);
                if(searchable.toLowerCase(Locale.ROOT).contains(query))visible.add(i);
            }
            refreshSelection.run();
        };
        countryFilter.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> parent,View view,int position,long id){filter.run();}
            public void onNothingSelected(AdapterView<?> parent){filter.run();}
        });
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence value,int start,int count,int after){}
            public void onTextChanged(CharSequence value,int start,int before,int count){filter.run();}
            public void afterTextChanged(Editable value){}
        });
        dialog.setContentView(root);dialog.setOnDismissListener(d->{probes.shutdownNow();InputMethodManager keyboard=(InputMethodManager)activity.getSystemService(Activity.INPUT_METHOD_SERVICE);if(keyboard!=null && search.getWindowToken()!=null)keyboard.hideSoftInputFromWindow(search.getWindowToken(),0);});
        Window window=dialog.getWindow();if(window!=null){window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BG));window.setStatusBarColor(BG);window.setNavigationBarColor(BG);window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);}
        if(window!=null)window.setWindowAnimations(android.R.style.Animation_InputMethod);dialog.show();if(window!=null){window.setLayout(-1,-1);window.getDecorView().requestApplyInsets();}root.setFocusableInTouchMode(true);root.requestFocus();list.setSelection(Math.max(0,selected));
        if(android.animation.ValueAnimator.areAnimatorsEnabled()){body.setAlpha(0);body.setTranslationY(dp(activity,42));body.animate().alpha(1).translationY(0).setInterpolator(new android.view.animation.PathInterpolator(.16f,1,.3f,1)).setDuration(330).start();}
        return dialog;
    }
}

