package local.airscanner.radar;

import android.hardware.usb.*;
import android.os.SystemClock;
import java.io.*;
import java.nio.*;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.zip.DeflaterOutputStream;

// ESP32-C3 ROM only. No downloaded code, RAM stub, or arbitrary file selection.
final class XiaoFlash {
    interface Progress { void report(String phase, int percent); }
    static final int SIZE = 4 * 1024 * 1024;
    static final String HASH = "c2dcc11b60ff6841bc23c1401816a3d38bfcb15239c9b8025c72a42cf5b3b9f6";
    private final UsbDeviceConnection port;
    private UsbInterface control, data;
    private UsbEndpoint in, out;
    private final byte[] buffer = new byte[4096];
    private int pos, count;
    private boolean writing;
    private final Progress progress;

    XiaoFlash(UsbManager usb, UsbDevice board, Progress progress) throws IOException {
        this.progress = progress;
        if (board.getVendorId()!=0x303a || board.getProductId()!=0x1001 || !usb.hasPermission(board))
            throw new IOException("Connect the XIAO and allow USB access.");
        for (int i=0; i<board.getInterfaceCount(); i++) {
            UsbInterface f=board.getInterface(i);
            if (f.getInterfaceClass()==2) control=f;
            if (f.getInterfaceClass()!=10) continue;
            data=f;
            for (int j=0;j<f.getEndpointCount();j++) {
                UsbEndpoint ep=f.getEndpoint(j);
                if (ep.getType()!=UsbConstants.USB_ENDPOINT_XFER_BULK) continue;
                if (ep.getDirection()==UsbConstants.USB_DIR_IN) in=ep;
                else out=ep;
            }
        }
        if (in==null || out==null || control==null) throw new IOException("USB serial interface missing.");
        port=usb.openDevice(board);
        if (port==null) throw new IOException("USB unavailable.");
    }

    private void lines(int value) throws IOException {
        if (port.controlTransfer(0x21,0x22,value,control.getId(),null,0,800)<0)
            throw new IOException("USB reset failed. Reconnect in BOOT mode.");
    }
    private void reset() throws IOException {
        lines(2); SystemClock.sleep(120); lines(0);
    }
    private static byte[] words(int... fields) {
        ByteBuffer block=ByteBuffer.allocate(fields.length*4).order(ByteOrder.LITTLE_ENDIAN);
        for (int field:fields) block.putInt(field);
        return block.array();
    }
    private static int number(byte[] b,int offset) {
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).getInt(offset);
    }
    private static String digest(byte[] bytes,String algorithm) throws Exception {
        StringBuilder s=new StringBuilder();
        for(byte b:MessageDigest.getInstance(algorithm).digest(bytes))
            s.append(Integer.toHexString(256+(b&255)).substring(1));
        return s.toString();
    }
    private byte[] command(int op,byte[] payload,int checksum,int timeout) throws IOException {
        ByteArrayOutputStream packet=new ByteArrayOutputStream();
        packet.write(0xc0);
        for(byte[] part:new byte[][]{words((payload.length<<16)|(op<<8),checksum),payload}) {
            for(byte b:part) {
                int c=b&255;
                if(c==0xc0 || c==0xdb) {packet.write(0xdb);packet.write(c==0xc0?0xdc:0xdd);}
                else packet.write(c);
            }
        }
        packet.write(0xc0);
        byte[] request=packet.toByteArray();
        if(port.bulkTransfer(out,request,request.length,3000)!=request.length)
            throw new IOException("USB write interrupted.");
        long until=SystemClock.elapsedRealtime()+timeout;
        byte[] reply=new byte[256];
        int n=-1;
        boolean escape=false;
        while(SystemClock.elapsedRealtime()<until) {
            if(pos>=count) {
                count=port.bulkTransfer(in,buffer,buffer.length,250);
                pos=0;
                if(count<=0) continue;
            }
            int c=buffer[pos++]&255;
            if(c==0xc0) {
                if(n>=12 && reply[0]==1 && (reply[1]&255)==op &&
                        n==8+(reply[2]&255)+256*(reply[3]&255)) {
                    if(reply[n-4]!=0) throw new IOException("Board rejected command "+op+" (error "+(reply[n-3]&255)+").");
                    return Arrays.copyOf(reply,n-4);
                }
                n=0; escape=false; continue;
            }
            if(n<0 || n>=reply.length) continue;
            if(escape) {c=c==0xdc?0xc0:0xdb;escape=false;}
            else if(c==0xdb) {escape=true;continue;}
            reply[n++]=(byte)c;
        }
        throw new IOException("No reply to command "+op+". Hold BOOT while reconnecting USB and retry.");
    }
    private byte[] call(int op,int... args) throws IOException {
        return command(op,words(args),0,2500);
    }
    private int read(int offset) throws IOException {return number(call(10,0x60002000+offset),4);}
    private void write(int offset,int value) throws IOException {call(9,0x60002000+offset,value,-1,0);}
    private void identify() throws IOException {
        // USB Serial/JTAG reset sequence, followed by ROM SYNC.
        lines(0);SystemClock.sleep(100);lines(1);SystemClock.sleep(100);
        lines(3);lines(2);SystemClock.sleep(100);lines(0);SystemClock.sleep(150);
        byte[] sync=new byte[36];
        Arrays.fill(sync,(byte)0x55);
        sync[0]=7;sync[1]=7;sync[2]=18;sync[3]=32;
        for(int i=0;;i++) {
            try {command(8,sync,0,600);break;}
            catch(IOException e) {if(i>=4) throw e;}
        }
        byte[] info=call(0x14);
        if(info.length<28 || number(info,20)!=5) throw new IOException("Only ESP32-C3 is supported.");
        if((number(info,8)&5)!=0 || info[12]!=0) throw new IOException("Protected chip. Installation blocked.");
        call(13,0,0);
        // Read JEDEC capacity before allowing any erase.
        int usr=read(0x18),usr2=read(0x20),length=read(0x28);
        write(0x28,23);write(0x18,0x90000000);write(0x20,0x7000009f);
        write(0x58,0);write(0,1<<18);
        for(int i=0;(read(0)&(1<<18))!=0;i++) if(i>12) throw new IOException("Flash ID timed out.");
        int id=read(0x58);
        write(0x18,usr);write(0x20,usr2);write(0x28,length);
        if(((id>>>16)&255)!=22) throw new IOException("Expected 4 MB flash. Installation blocked.");
        call(11,0,SIZE,65536,4096,256,0xffff);
    }
    void run(InputStream stream,boolean install) throws Exception {
        boolean claimed=false;
        try {
            byte[] image=new byte[SIZE];
            DataInputStream input=new DataInputStream(stream);
            input.readFully(image);
            if(input.read()!=-1 || !HASH.equals(digest(image,"SHA-256")))
                throw new IOException("Invalid firmware image.");
            if(!port.claimInterface(control,true) || !port.claimInterface(data,true))
                throw new IOException("USB busy. Reconnect the XIAO.");
            claimed=true;
            progress.report("Checking ESP32-C3 and flash size",2);
            identify();
            if(!install) return;
            // ROM returns the MD5 as ASCII. SHA-256 pins the bundled input separately.
            String expected=digest(image,"MD5");
            progress.report("Comparing the installed image",4);
            byte[] actual=command(0x13,words(0,SIZE,0,0),0,65000);
            if(expected.equals(new String(actual,8,actual.length-8,"US-ASCII"))) {
                progress.report("Image already verified",100);
                return;
            }
            ByteArrayOutputStream packed=new ByteArrayOutputStream();
            try(DeflaterOutputStream zip=new DeflaterOutputStream(packed)){zip.write(image);}
            byte[] bytes=packed.toByteArray();
            int blocks=(bytes.length+1023)/1024;
            progress.report("Preparing flash · keep USB connected",5);
            writing=true;
            command(0x10,words(SIZE,blocks,1024,0,0),0,120000);
            int previous=-1;
            for(int i=0;i<blocks;i++) {
                int len=Math.min(1024,bytes.length-i*1024);
                byte[] payload=Arrays.copyOf(words(len,i,0,0),16+len);
                System.arraycopy(bytes,i*1024,payload,16,len);
                int xor=0xef;
                for(int j=16;j<payload.length;j++) xor^=payload[j]&255;
                command(0x11,payload,xor,45000);
                int pct=10+84*(i+1)/blocks;
                if(pct!=previous) progress.report("Writing firmware",pct);
                previous=pct;
            }
            progress.report("Verifying all 4 MB",96);
            byte[] result=command(0x13,words(0,SIZE,0,0),0,65000);
            if(!expected.equals(new String(result,8,result.length-8,"US-ASCII")))
                throw new IOException("Flash verification failed.");
            writing=false;
        } finally {
            if(claimed && !writing) try {reset();} catch(IOException ignored) {}
            port.close();
        }
    }
}
