package local.airscanner.radar;

import java.net.URL;
import java.io.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

final class AirUpdates {
    static final String VERSION="1.70.0";
    static final String RELEASES="https://github.com/viruskrew/AirScanner/releases/latest";
    static boolean newer(String tag) {
        if(!tag.matches("v?[0-9]{1,6}\\.[0-9]{1,6}\\.[0-9]{1,6}(-r[0-9]{1,6})?")) return false;
        String[] bits=tag.replaceFirst("^v","").split("\\.|-r");
        String[] current=VERSION.split("\\.");
        for(int i=0;i<bits.length;i++) {
            int diff=Integer.parseInt(bits[i])-(i<3?Integer.parseInt(current[i]):0);
            if(diff!=0) return diff>0;
        }
        return false;
    }
    static String check() throws Exception {
        HttpsURLConnection connection=(HttpsURLConnection)new URL(
            "https://api.github.com/repos/viruskrew/AirScanner/releases/latest").openConnection();
        connection.setRequestProperty("User-Agent","AirScanner-Android/"+VERSION);
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(8000);
        connection.setInstanceFollowRedirects(false);
        try {
            if(connection.getResponseCode()!=200) throw new IOException();
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try(InputStream input=connection.getInputStream()) {
                byte[] block=new byte[8192];
                for(int n;(n=input.read(block))!=-1;) {
                    if(bytes.size()+n>524288) throw new IOException();
                    bytes.write(block,0,n);
                }
            }
            JSONObject release=new JSONObject(bytes.toString("UTF-8"));
            String tag=release.getString("tag_name");
            if(!tag.matches("v?[0-9]{1,6}\\.[0-9]{1,6}\\.[0-9]{1,6}(-r[0-9]{1,6})?") ||
                release.optBoolean("draft") || release.optBoolean("prerelease")) throw new IOException();
            return tag;
        } finally { connection.disconnect(); }
    }
}
