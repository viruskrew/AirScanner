package local.airscanner.radar;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

// Only the verified APK is exposed, read-only, via a temporary Android URI grant.
public final class UpdateFile extends ContentProvider {
    static File file(Context c) {return new File(c.getCacheDir(),"airscanner-update.apk");}
    static Uri uri(Context c) {return Uri.parse("content://"+c.getPackageName()+".update/AirScanner.apk");}
    private void validate(Uri u) {
        if(!uri(getContext()).equals(u)) throw new IllegalArgumentException("Unknown file");
    }
    @Override public boolean onCreate(){return true;}
    @Override public String getType(Uri u){validate(u);return "application/vnd.android.package-archive";}
    @Override public ParcelFileDescriptor openFile(Uri u,String mode) throws FileNotFoundException {
        validate(u);
        if(!"r".equals(mode)) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file(getContext()),ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri u,String[] fields,String s,String[] a,String sort){
        validate(u);
        if(fields==null) fields=new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE};
        MatrixCursor c=new MatrixCursor(fields);
        MatrixCursor.RowBuilder row=c.newRow();
        for(String f:fields) {
            if(OpenableColumns.SIZE.equals(f)) row.add(file(getContext()).length());
            else if(OpenableColumns.DISPLAY_NAME.equals(f)) row.add("AirScanner.apk");
            else row.add(null);
        }
        return c;
    }
    @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
}
