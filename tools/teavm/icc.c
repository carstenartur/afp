// One instance per document worker. All storage dies with the worker.
#include <lcms2.h>
#include <stdlib.h>

#define EXPORT(name) __attribute__((export_name(#name)))
#define PIXELS 16384
static unsigned char input[4 * PIXELS], output[3 * PIXELS];
static cmsHTRANSFORM transform;
static void *profile;
static unsigned size;

EXPORT(reserve) void *reserve(unsigned length) {
    if (profile || transform || length < 132 || length > 16777216) return NULL;
    size = length;
    return profile = malloc(length);
}

EXPORT(configure) int configure(void) {
    if (!profile) return 0;
    cmsHPROFILE src = cmsOpenProfileFromMem(profile, size);
    free(profile);
    profile = NULL;
    if (!src) return 0;
    cmsProfileClassSignature kind = cmsGetDeviceClass(src);
    cmsColorSpaceSignature pcs = cmsGetPCS(src);
    if (cmsGetColorSpace(src) == cmsSigCmykData &&
        (pcs == cmsSigXYZData || pcs == cmsSigLabData) &&
        (kind == cmsSigInputClass || kind == cmsSigDisplayClass || kind == cmsSigOutputClass)) {
        cmsHPROFILE dst = cmsCreate_sRGBProfile();
        if (dst) {
            transform = cmsCreateTransform(src, TYPE_CMYK_8, dst, TYPE_RGB_8,
                                           INTENT_RELATIVE_COLORIMETRIC, cmsFLAGS_NOOPTIMIZE);
            cmsCloseProfile(dst);
        }
    }
    cmsCloseProfile(src);
    return transform != NULL;
}

EXPORT(buffer) void *buffer(void) { return input; }

EXPORT(convert) void *convert(unsigned count) {
    if (!transform || count > PIXELS) return NULL;
    cmsDoTransform(transform, input, output, count);
    return output;
}
