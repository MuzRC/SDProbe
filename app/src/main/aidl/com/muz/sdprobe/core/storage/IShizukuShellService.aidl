package com.muz.sdprobe.core.storage;

interface IShizukuShellService {
    // Kod transaksi rasmi Shizuku untuk tamatkan servis dengan bersih
    void destroy() = 16777114;

    void exit() = 1;
    String runShellCommand(String command) = 2;
    String readSysFile(String path) = 3;
    String collectCardDiagnostics(String uuid, String mountPath) = 4;
}
