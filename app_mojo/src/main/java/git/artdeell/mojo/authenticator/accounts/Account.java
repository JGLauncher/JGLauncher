package git.artdeell.mojo.authenticator.accounts;


import android.graphics.BitmapFactory;
import android.util.Log;

import git.artdeell.mojo.Tools;
import git.artdeell.mojo.authenticator.AuthType;
import git.artdeell.mojo.utils.FileUtils;
import git.artdeell.mojo.utils.JSONUtils;

import java.io.*;
import java.net.URL;

import android.graphics.Bitmap;

import androidx.annotation.Keep;

import com.google.gson.JsonParseException;

import org.apache.commons.io.IOUtils;

@Keep
public class Account {
    protected transient File mSaveLocation;
    public String accessToken = "0"; // access token
    public String profileId = "00000000-0000-0000-0000-000000000000"; // profile UUID, for obtaining skin
    public String username = "Steve";
    public AuthType authType = AuthType.LOCAL;
    public boolean isMicrosoft = false;
    public String refreshToken = "0";
    public String xuid;
    public long expiresAt;
    private transient Bitmap mFaceCache;

    protected Account() {}

    public void updateSkinFace() {
        String skinFaceUrlTemplate = authType.skinUrl;
        if(skinFaceUrlTemplate == null) return;
        String skinFaceUrl = String.format(skinFaceUrlTemplate, username);
        try {
            Log.i("SkinLoader", "Updating skin face...");
            File skinFile = getSkinFaceFile();
            // Streaming it directly breaks on some devices
            byte[] skinBytes = IOUtils.toByteArray(new URL(skinFaceUrl));
            Bitmap skinBitmap = BitmapFactory.decodeByteArray(skinBytes, 0, skinBytes.length);
            if(skinBitmap == null) return;
            Bitmap skinFace = new SkinHeadRenderer().render(100, skinBitmap);
            skinBitmap.recycle();
            if(skinFace == null) return;
            try(FileOutputStream fileOutputStream = new FileOutputStream(skinFile)) {
                skinFace.compress(Bitmap.CompressFormat.WEBP, 90, fileOutputStream);
            }
            Log.i("SkinLoader", "Update skin face success");
        } catch (IOException e) {
            // Skin refresh limit, no internet connection, etc...
            // Simply ignore updating skin face
            Log.w("SkinLoader", "Could not update skin face", e);
        }
    }

    public boolean isLocal(){
        return accessToken.equals("0");
    }

    public Account toLocal() {
        Account localAccount = new Account();
        localAccount.username = this.username;
        localAccount.authType = AuthType.LOCAL;
        return localAccount;
    }

    public void save() throws IOException {
        if(mSaveLocation == null) throw new RuntimeException("Not supposed to save ephemeral account");
        FileUtils.ensureParentDirectory(mSaveLocation);
        JSONUtils.writeToFile(mSaveLocation, this);
    }

    public Account reload() {
        try {
            Account account = JSONUtils.readFromFile(mSaveLocation, Account.class);
            if(account == null) return null;
            account.mSaveLocation = mSaveLocation;
            return account;
        }catch (IOException | JsonParseException e) {
            return null;
        }
     }

    /** Imports a modern Java Edition PNG skin and stores it beside this account record. */
    public synchronized void importSkin(InputStream input) throws IOException {
        if (mSaveLocation == null) throw new IOException("Account is not saved");
        File skinFile = getCustomSkinFile();
        File tempFile = new File(skinFile.getParentFile(), skinFile.getName() + ".tmp");
        try (FileOutputStream output = new FileOutputStream(tempFile)) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        }
        Bitmap skin = BitmapFactory.decodeFile(tempFile.getAbsolutePath());
        if (skin == null || skin.getWidth() % 64 != 0 || skin.getHeight() != skin.getWidth()) {
            if (skin != null) skin.recycle();
            tempFile.delete();
            throw new IOException("Invalid skin. Use a modern square 64x64 PNG (HD skins supported).");
        }
        Bitmap face = new SkinHeadRenderer().render(100, skin);
        skin.recycle();
        if (face == null) {
            tempFile.delete();
            throw new IOException("Could not render skin preview");
        }
        if (skinFile.exists() && !skinFile.delete()) {
            face.recycle();
            tempFile.delete();
            throw new IOException("Could not replace previous skin");
        }
        if (!tempFile.renameTo(skinFile)) {
            face.recycle();
            tempFile.delete();
            throw new IOException("Could not save skin");
        }
        File faceFile = getCustomSkinFaceFile();
        try (FileOutputStream output = new FileOutputStream(faceFile)) {
            face.compress(Bitmap.CompressFormat.WEBP, 90, output);
        } finally {
            face.recycle();
        }
        mFaceCache = null;
        save();
    }

    public Bitmap getSkinFace(){
        File customSkinFile = getCustomSkinFile();
        if (customSkinFile != null && customSkinFile.exists()) {
            File customFaceFile = getCustomSkinFaceFile();
            if (mFaceCache == null && customFaceFile.exists()) {
                mFaceCache = BitmapFactory.decodeFile(customFaceFile.getAbsolutePath());
            }
            if (mFaceCache != null) return mFaceCache;
            Bitmap skin = BitmapFactory.decodeFile(customSkinFile.getAbsolutePath());
            if (skin == null) return null;
            mFaceCache = new SkinHeadRenderer().render(100, skin);
            skin.recycle();
            return mFaceCache;
        }
        if(isLocal()) return null;
        File skinFaceFile = getSkinFaceFile();
        if(!skinFaceFile.exists()) return null;
        if(mFaceCache == null) {
            mFaceCache = BitmapFactory.decodeFile(skinFaceFile.getAbsolutePath());
        }
        return mFaceCache;
    }

    private File getCustomSkinFile() {
        if (mSaveLocation == null) return null;
        return new File(mSaveLocation.getParentFile(), mSaveLocation.getName() + ".skin.png");
    }

    private File getCustomSkinFaceFile() {
        if (mSaveLocation == null) return null;
        return new File(mSaveLocation.getParentFile(), mSaveLocation.getName() + ".skin-face.webp");
    }

    private File getSkinFaceFile() {
        return new File(Tools.DIR_CACHE,  "skin-face-" + profileId +"-"+authType.name() + ".webp");
    }
}
