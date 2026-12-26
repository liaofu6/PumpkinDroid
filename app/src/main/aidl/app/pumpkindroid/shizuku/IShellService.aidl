package app.pumpkindroid.shizuku;

import android.os.ParcelFileDescriptor;

interface IShellService {
    String exec(String command);
    String installApk(in ParcelFileDescriptor apk);
}
