package io.github.nrshafi.kerf.core.shizuku;

interface ICacheCleanerService {
    void destroy() = 16777114;
    long trimSystemCaches(long targetFreeBytes) = 1;
    String scanPublicAppCachesJson() = 2;
    long deletePublicAppCaches(in String[] packageNames) = 3;
}
