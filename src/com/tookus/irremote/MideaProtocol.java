package com.tookus.irremote;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
/** Midea M-Smart LAN discovery (v7.45). Humidifier type FD,
 * dehumidifier A1. Broadcast UDP 6445/20086; replies carry type,
 * model, protocol V2/V3 and TCP port. V3 control needs a per-device
 * token/key issued by Midea cloud -- never guessed here. */
public final class MideaProtocol {
 private MideaProtocol(){}
 public static byte[] broadcastMessage(){
  int[] v={0x5A,0x5A,0x01,0x11,0x48,0x00,0x92,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0x7F,0x75,0xBD,0x6B,0x3E,0x4F,0x8B,0x76,0x2E,0x84,0x9C,0x6E,0x57,0x8D,0x65,0x90,0x03,0x6E,0x9D,0x43,0x42,0xA5,0x0F,0x1F,0x56,0x9E,0xB8,0xEC,0x91,0x8E,0x92,0xE5};
  byte[] b=new byte[v.length]; for(int i=0;i<v.length;i++)b[i]=(byte)v[i]; return b;
 }
 public static String typeLabel(int t){return t==0xFD?"Humidifier":t==0xA1?"Dehumidifier":t==0xFC?"Air purifier":"Midea appliance";}
 public static boolean isHumidifierType(int t){return t==0xFD||t==0xA1;}
 /** Parse reply -> {typeHex,label,model,protocol,port,ssid} or null. */
 public static String[] parseDiscovery(byte[] d,int len){
  try{
   if(d==null||len<104)return null;
   int protocol; byte[] data=d;
   if((d[0]&0xFF)==0x5A&&(d[1]&0xFF)==0x5A)protocol=2;
   else if((d[0]&0xFF)==0x83&&(d[1]&0xFF)==0x70){protocol=3;data=java.util.Arrays.copyOfRange(d,8,len-16);}
   else return null;
   if(data.length<72)return null;
   byte[] enc=java.util.Arrays.copyOfRange(data,40,data.length-16);
   Cipher c=Cipher.getInstance("AES/ECB/NoPadding");
   c.init(Cipher.DECRYPT_MODE,new SecretKeySpec(discoveryKey(),"AES"));
   byte[] reply=c.doFinal(enc);
   // strip PKCS7
   int pad=reply[reply.length-1]&0xFF;
   if(pad>0&&pad<=16)reply=java.util.Arrays.copyOf(reply,reply.length-pad);
   if(reply.length<=41)return null;
   int ssidLen=reply[40]&0xFF;
   if(41+ssidLen>reply.length)return null;
   String ssid=new String(reply,41,ssidLen,StandardCharsets.US_ASCII);
   String[] parts=ssid.split("_");
   if(parts.length<2)return null;
   int type=Integer.parseInt(parts[1],16);
   int port=0; for(int i=0;i<4;i++){int b=reply[4+i]&0xFF; if(b==0)break; port=(port<<8)|b;}
   // bytes2port in reference is big-endian-ish; sanity clamp
   if(port<=0||port>65535)port=6444;
   String model=new String(reply,17,8,StandardCharsets.US_ASCII).replace("\0","").trim();
   return new String[]{Integer.toHexString(type).toUpperCase(Locale.US),typeLabel(type),model,""+protocol,""+port,ssid};
  }catch(Exception e){return null;}
 }
 static byte[] discoveryKey(){
  // 141661095494369103254425781617665632877 in hex
  java.math.BigInteger n=new java.math.BigInteger("141661095494369103254425781617665632877");
  byte[] b=n.toByteArray(); if(b.length>16)b=java.util.Arrays.copyOfRange(b,b.length-16,b.length);
  return b;
 }
 public static boolean looksLikeHumidifier(String s){
  if(s==null)return false; String x=s.toLowerCase(Locale.US);
  return x.contains("humidifier")||x.contains("dehumidifier")||x.contains("humidistat");
 }
}
