// tinyasr for Engine.kt. Every call comes from the one recognition thread.
#define _GNU_SOURCE
#include <android/asset_manager_jni.h>
#include <jni.h>
#include <sched.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "tinyasr.h"
#include "tinylid.h"

#define FN(name) JNIEXPORT JNICALL Java_com_saturnstudio_tinykey_Engine_##name

static void fail(JNIEnv *env, const char *what) {
    (*env)->ThrowNew(env, (*env)->FindClass(env, "java/lang/IllegalStateException"), what);
}

static AAsset *open_asset(JNIEnv *env, jobject assets, const char *name) {
    AAsset *a = AAssetManager_open(AAssetManager_fromJava(env, assets), name, AASSET_MODE_BUFFER);
    if (a != NULL && AAsset_getBuffer(a) == NULL) { AAsset_close(a); a = NULL; }   // stored uncompressed: a mapping
    return a;
}

// Steps wait for their slowest thread, so only the fastest cores take part. Returns how many there are (0: unknown).
// The system lifts the pin when the app goes to the background, so this is called before every recognition.
jint FN(pinToBigCores)(JNIEnv *env, jobject self) {
    int cap[CPU_SETSIZE], n = 0, max = 0, big = 0;
    for (; n < CPU_SETSIZE; n++) {
        char path[64];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (f == NULL) {
            snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpufreq/cpuinfo_max_freq", n);
            f = fopen(path, "r");
        }
        if (f == NULL) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max) max = cap[n];
    }
    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < n; i++) if (max > 0 && cap[i] * 10LL >= max * 9LL) { CPU_SET(i, &set); big++; }
    if (big == 0 || sched_setaffinity(0, sizeof set, &set) != 0) return 0;
    return big;
}

jlong FN(loadRecognizer)(JNIEnv *env, jobject self, jobject assets, jstring name, jint threads) {
    const char *path = (*env)->GetStringUTFChars(env, name, NULL);
    AAsset *asr = open_asset(env, assets, path), *vad = open_asset(env, assets, "models/silero_vad.onnx");
    (*env)->ReleaseStringUTFChars(env, name, path);
    char err[512] = "the model is missing";
    tinyasr_models *m = NULL;
    if (asr != NULL && vad != NULL)
        m = tinyasr_load(AAsset_getBuffer(asr), (size_t)AAsset_getLength64(asr), AAsset_getBuffer(vad),
                         (size_t)AAsset_getLength64(vad), err, sizeof err);
    if (asr != NULL) AAsset_close(asr);
    if (vad != NULL) AAsset_close(vad);
    if (m == NULL) { fail(env, err); return 0; }
    if (threads > 1) tinyasr_set_threads(m, (uint32_t)threads);
    return (jlong)(intptr_t)m;
}

void FN(freeRecognizer)(JNIEnv *env, jobject self, jlong m) { tinyasr_free((tinyasr_models *)(intptr_t)m); }

jlong FN(loadLanguageId)(JNIEnv *env, jobject self, jobject assets, jint threads) {
    AAsset *lid = open_asset(env, assets, "models/tinylid.bin"), *vad = open_asset(env, assets, "models/silero_vad.onnx");
    TinylidModel *m = lid == NULL ? NULL : tinylid_load(AAsset_getBuffer(lid), (size_t)AAsset_getLength64(lid));
    if (m != NULL && threads > 1) tinylid_set_threads(m, (uint32_t)threads);
    if (m != NULL && vad != NULL) tinylid_set_vad(m, AAsset_getBuffer(vad), (size_t)AAsset_getLength64(vad));
    if (lid != NULL) AAsset_close(lid);
    if (vad != NULL) AAsset_close(vad);
    if (m == NULL) fail(env, "tinylid.bin");
    return (jlong)(intptr_t)m;
}

void FN(freeLanguageId)(JNIEnv *env, jobject self, jlong m) { tinylid_free((TinylidModel *)(intptr_t)m); }

// The candidate spoken in the audio, or null when there is no speech.
jstring FN(detect)(JNIEnv *env, jobject self, jlong lid, jfloatArray pcm, jstring candidates) {
    char lang[32] = "";
    float p = 0;
    const char *among = (*env)->GetStringUTFChars(env, candidates, NULL);
    jfloat *x = (*env)->GetFloatArrayElements(env, pcm, NULL);
    int ok = x != NULL && tinylid_detect((TinylidModel *)(intptr_t)lid, x, (size_t)(*env)->GetArrayLength(env, pcm),
                                         among, lang, sizeof lang, &p) == 1;
    if (x != NULL) (*env)->ReleaseFloatArrayElements(env, pcm, x, JNI_ABORT);
    (*env)->ReleaseStringUTFChars(env, candidates, among);
    return ok ? (*env)->NewStringUTF(env, lang) : NULL;
}

// The recognized words: tinyasr's JSON arrays, one per line, as UTF-8 bytes (NewStringUTF wants another encoding).
jbyteArray FN(recognize)(JNIEnv *env, jobject self, jlong models, jstring lang, jfloatArray pcm) {
    char err[512] = "";
    const char *code = (*env)->GetStringUTFChars(env, lang, NULL);
    tinyasr_file *f = tinyasr_file_new((tinyasr_models *)(intptr_t)models, code, 0, err, sizeof err);
    (*env)->ReleaseStringUTFChars(env, lang, code);
    if (f == NULL) { fail(env, err); return NULL; }
    jfloat *x = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (x != NULL) {
        tinyasr_file_push(f, x, (size_t)(*env)->GetArrayLength(env, pcm));
        (*env)->ReleaseFloatArrayElements(env, pcm, x, JNI_ABORT);
    }
    tinyasr_file_finish(f);
    char *all = NULL;
    size_t len = 0;
    for (const char *s; (s = tinyasr_file_next(f)) != NULL;) {
        size_t n = strlen(s);
        char *more = realloc(all, len + n + 1);
        if (more == NULL) break;
        all = more;
        memcpy(all + len, s, n);
        all[len + n] = '\n';
        len += n + 1;
    }
    tinyasr_file_free(f);
    jbyteArray out = (*env)->NewByteArray(env, (jsize)len);
    if (out != NULL && len > 0) (*env)->SetByteArrayRegion(env, out, 0, (jsize)len, (const jbyte *)all);
    free(all);
    return out;
}
