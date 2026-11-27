package ru.colpak.share;

import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.util.EnumMap;

/** Offline QR with a four-module quiet zone; never sends the proxy secret to a service. */
public final class ProxyQr {
    public static BitMatrix encode(String link,int size)throws WriterException{
        EnumMap<EncodeHintType,Object> options=new EnumMap<>(EncodeHintType.class);
        options.put(EncodeHintType.CHARACTER_SET,"UTF-8");options.put(EncodeHintType.MARGIN,4);options.put(EncodeHintType.ERROR_CORRECTION,ErrorCorrectionLevel.M);
        return new QRCodeWriter().encode(link,BarcodeFormat.QR_CODE,size,size,options);
    }
}
