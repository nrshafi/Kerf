package io.github.nrshafi.kerf.core.shizuku;

interface ICacheCleanerService {
    void destroy() = 16777114;
    long trimSystemCaches(long targetFreeBytes) = 1;
    String scanPublicAppCachesJson() = 2;
    long deletePublicAppCaches(in String[] packageNames) = 3;
    String scanLeftoverFoldersJson(in String[] installedPackages) = 4;
    long deleteShizukuLeftoverPaths(in String[] paths) = 5;
    int injectInputTap(int x, int y) = 6;
    int injectInputSwipe(int x1, int y1, int x2, int y2, int durationMs) = 7;
    int injectInputKeyEvent(int keyCode) = 8;
    int captureScreenshot(String outputPath) = 9;
    int bringHostAppToFront() = 10;
}
