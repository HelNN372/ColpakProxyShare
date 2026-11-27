package ru.colpak.share;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import org.json.JSONObject;

public final class SubscriptionStatus {
    public final String title;
    public final long usedBytes, limitBytes, expirySeconds;

    private SubscriptionStatus(String title, long usedBytes, long limitBytes, long expirySeconds) {
        this.title=title;
        this.usedBytes=usedBytes;
        this.limitBytes=limitBytes;
        this.expirySeconds=expirySeconds;
    }

    static SubscriptionStatus parse(String rawTitle, String userInfo) {
        long upload=-1, download=-1, total=-1, expire=-1;
        if(userInfo!=null && userInfo.length()<=4096){
            for(String field:userInfo.split(";")){
                String[] parts=field.split("=",2);
                if(parts.length!=2)continue;
                long value;
                try{value=Long.parseLong(parts[1].trim());}catch(NumberFormatException ignored){continue;}
                if(value<0)continue;
                switch(parts[0].trim().toLowerCase(Locale.ROOT)){
                    case "upload": upload=value;break;
                    case "download": download=value;break;
                    case "total": total=value;break;
                    case "expire": if(value<=253402300799L)expire=value;break;
                    default: break;
                }
            }
        }
        long used=-1;
        if(upload>=0 && download>=0)used=upload>Long.MAX_VALUE-download?Long.MAX_VALUE:upload+download;
        String title=rawTitle==null?"":rawTitle.trim();
        if(title.startsWith("base64:") && title.length()<=4096){
            try{title=new String(Base64.getDecoder().decode(title.substring(7).trim()),StandardCharsets.UTF_8);}
            catch(IllegalArgumentException ignored){title="";}
        }
        title=title.replaceAll("[\\p{Cc}\\p{Cf}]", " ").trim();
        if(title.codePointCount(0,title.length())>100)title=title.substring(0,title.offsetByCodePoints(0,100));
        return new SubscriptionStatus(title,used,total,expire);
    }

    JSONObject toJson() throws org.json.JSONException {
        return new JSONObject().put("title",title).put("used",usedBytes).put("total",limitBytes).put("expire",expirySeconds);
    }

    static SubscriptionStatus fromJson(JSONObject value) {
        return new SubscriptionStatus(value.optString("title"),value.optLong("used",-1),
            value.optLong("total",-1),value.optLong("expire",-1));
    }
}
