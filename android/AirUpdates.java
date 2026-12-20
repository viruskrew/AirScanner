package local.airscanner.radar;

import java.net.URL;
import java.io.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

final class AirUpdates {
    static final String VERSION="1.70.2";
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
        static final class Release {
        final String tag,hash,path;
        final int size;
        Release(JSONObject json) throws Exception {
            tag=json.getString("tag_name");
            if(!tag.matches("v?[0-9]{1,6}\\.[0-9]{1,6}\\.[0-9]{1,6}(-r[0-9]{1,6})?") ||
                json.optBoolean("draft") || json.optBoolean("prerelease")) throw new IOException();
            String name="AirScanner-EN-"+tag.replaceFirst("^v","")+".apk";
            path="https://github.com/viruskrew/AirScanner/releases/download/"+tag+"/"+name;
            org.json.JSONArray list=json.getJSONArray("assets");
            for(int i=0;i<list.length();i++) {
                JSONObject item=list.getJSONObject(i);
                if(!name.equals(item.getString("name")) || !path.equals(item.getString("browser_download_url"))) continue;
                String digest=item.optString("digest");
                if(!digest.matches("sha256:[a-f0-9]{64}")) throw new IOException();
                hash=digest.substring(7);
                size=item.getInt("size");
                if(size<1 || size>64*1024*1024) throw new IOException();
                return;
            }
            throw new IOException("Missing release APK");
        }
    }
    static String hex(byte[] data) {
        StringBuilder result=new StringBuilder();
        for(byte b:data) result.append(Integer.toHexString(256+(b&255)).substring(1));
        return result.toString();
    }
    static String digest(File file) throws Exception {
        java.security.MessageDigest sha=java.security.MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(file)) {
            byte[] buffer=new byte[16384];
            for(int n;(n=in.read(buffer))!=-1;) sha.update(buffer,0,n);
        }
        return hex(sha.digest());
    }
    @SuppressWarnings("deprecation")
    static void verify(android.content.Context context,Release r,File apk) throws Exception {
        if(!newer(r.tag) || apk.length()!=r.size || !digest(apk).equals(r.hash)) throw new SecurityException();
        android.content.pm.PackageManager pm=context.getPackageManager();
        boolean modern=android.os.Build.VERSION.SDK_INT>=28;
        int flags=modern?android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES:android.content.pm.PackageManager.GET_SIGNATURES;
        android.content.pm.PackageInfo installed=pm.getPackageInfo(context.getPackageName(),flags);
        android.content.pm.PackageInfo next=pm.getPackageArchiveInfo(apk.getAbsolutePath(),flags);
        if(next==null || !installed.packageName.equals(next.packageName) ||
            !r.tag.replaceFirst("^v","").equals(next.versionName) ||
            (modern?next.getLongVersionCode()<=installed.getLongVersionCode():next.versionCode<=installed.versionCode))
            throw new SecurityException();
        android.content.pm.Signature[] a=modern?installed.signingInfo.getApkContentsSigners():installed.signatures;
        android.content.pm.Signature[] b=modern?next.signingInfo.getApkContentsSigners():next.signatures;
        if(a==null || a.length!=1 || !java.util.Arrays.equals(a,b)) throw new SecurityException();
    }
    static void download(android.content.Context c,Release r,java.util.function.IntConsumer progress) throws Exception {
        File target=UpdateFile.file(c);
        File tmp=File.createTempFile("air-",".apk",c.getCacheDir());
        try {
            URL url=new URL(r.path);
            for(int redirect=0;redirect<4;redirect++) {
                if(!"https".equals(url.getProtocol()) || url.getUserInfo()!=null ||
                    (!"github.com".equals(url.getHost()) && !"release-assets.githubusercontent.com".equals(url.getHost())
                     && !"objects.githubusercontent.com".equals(url.getHost()))) throw new SecurityException();
                HttpsURLConnection conn=(HttpsURLConnection)url.openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(20000);
                try {
                    int status=conn.getResponseCode();
                    if(status==301 || status==302 || status==307 || status==308) {
                        url=new URL(url,conn.getHeaderField("Location"));continue;
                    }
                    if(status!=200) throw new IOException();
                    int total=0;
                    try(InputStream input=conn.getInputStream(); FileOutputStream output=new FileOutputStream(tmp)) {
                        byte[] buf=new byte[16384];
                        for(int n;(n=input.read(buf))!=-1;) {
                            total+=n;
                            if(total>r.size) throw new SecurityException();
                            output.write(buf,0,n);
                            progress.accept((int)(100L*total/r.size));
                        }
                    }
                    verify(c,r,tmp);
                    if(!tmp.renameTo(target)) throw new IOException();
                    return;
                } finally {conn.disconnect();}
            }
            throw new IOException();
        } finally {tmp.delete();}
    }


    static Release check() throws Exception {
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
            return new Release(release);
        } finally { connection.disconnect(); }
    }
}
