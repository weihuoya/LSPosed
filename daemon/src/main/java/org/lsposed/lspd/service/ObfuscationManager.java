package org.lsposed.lspd.service;

import android.annotation.SuppressLint;
import android.os.Build;
import android.os.Process;
import android.os.SharedMemory;

import java.util.HashMap;

public class ObfuscationManager {
    private static boolean nativeLoaded = false;

    static {
        loadNative();
    }

    @SuppressLint("UnsafeDynamicallyLoadedCode")
    static synchronized void loadNative() {
        if (nativeLoaded) return;
        String classPath = System.getProperty("java.class.path");
        var abi = Process.is64Bit() ? Build.SUPPORTED_64_BIT_ABIS[0] : Build.SUPPORTED_32_BIT_ABIS[0];
        System.load(classPath + "!/lib/" + abi + "/" + System.mapLibraryName("daemon"));
        nativeLoaded = true;
    }

    // For module dexes
    static native SharedMemory obfuscateDex(SharedMemory memory);

    // generates signature
    static native HashMap<String, String> getSignatures();

    static native void setupMountNamespace();
}
