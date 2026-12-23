package org.telegram.messenger.niagram;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.UserConfig;

/** Per-login encrypted profile. A stored profile alone never starts a transport. */
public final class NiagramShadowsocksStore {
    private static final String ALIAS="niagram.classic.shadowsocks.v1";
    private NiagramShadowsocksStore() {}
    private static SecretKey key()throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
        if(!store.containsAlias(ALIAS)){
            KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            return generator.generateKey();
        }
        return (SecretKey)store.getKey(ALIAS,null);
    }
    private static String owner(int slot)throws Exception {
        if(slot<0||slot>=UserConfig.MAX_ACCOUNT_COUNT)throw new Exception("Shadowsocks account");
        UserConfig account=UserConfig.getInstance(slot);
        if(!account.isClientActivated()||account.getClientUserId()<=0)throw new Exception("Shadowsocks account");
        return slot+":"+account.getClientUserId()+":"+account.loginTime;
    }
    private static AtomicFile file(int slot)throws Exception {
        String owner=owner(slot);File directory=new File(ApplicationLoader.applicationContext.getNoBackupFilesDir(),"niagram_ss");
        if(!directory.isDirectory()&&!directory.mkdirs())throw new Exception("Shadowsocks storage");
        return new AtomicFile(new File(directory,"profile_"+slot+".bin"));
    }
    public static synchronized void save(int slot,String source)throws Exception {
        NiagramShadowsocksProfile.parse(source);String owner=owner(slot);
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());cipher.updateAAD(owner.getBytes(StandardCharsets.UTF_8));
        byte[] clear=source.getBytes(StandardCharsets.UTF_8),encrypted;
        try{encrypted=cipher.doFinal(clear);}finally{Arrays.fill(clear,(byte)0);}
        AtomicFile file=file(slot);FileOutputStream stream=null;
        try{stream=file.startWrite();DataOutputStream out=new DataOutputStream(stream);out.writeInt(1);out.writeInt(cipher.getIV().length);out.write(cipher.getIV());out.writeInt(encrypted.length);out.write(encrypted);out.flush();file.finishWrite(stream);}
        catch(Exception failure){if(stream!=null)file.failWrite(stream);throw failure;}
    }
    public static synchronized NiagramShadowsocksProfile load(int slot)throws Exception {
        String owner=owner(slot);AtomicFile file=file(slot);
        try(DataInputStream in=new DataInputStream(file.openRead())){
            if(in.readInt()!=1)throw new Exception("Shadowsocks storage");int ivSize=in.readInt();if(ivSize!=12)throw new Exception("Shadowsocks storage");
            byte[] iv=new byte[ivSize];in.readFully(iv);int size=in.readInt();if(size<16||size>NiagramShadowsocksProfile.MAX_SOURCE*4+16)throw new Exception("Shadowsocks storage");
            byte[] data=new byte[size];in.readFully(data);if(in.read()!=-1)throw new Exception("Shadowsocks storage");
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,iv));cipher.updateAAD(owner.getBytes(StandardCharsets.UTF_8));
            byte[] clear=cipher.doFinal(data);try{return NiagramShadowsocksProfile.parse(new String(clear,StandardCharsets.UTF_8));}finally{Arrays.fill(clear,(byte)0);}
        }
    }
    public static synchronized void delete(int slot)throws Exception {
        owner(slot);
        if(NiagramShadowsocksController.hasLease())throw new Exception("Shadowsocks connection active");
        AtomicFile stored=file(slot);stored.delete();
        if(stored.getBaseFile().exists())throw new Exception("Shadowsocks storage");
    }
}
