/* Мост между org.zebra.Speech и tinyasr. Каждый объект трогает только один поток. */
#define _GNU_SOURCE
#include <jni.h>
#include <sched.h>
#include <stdio.h>
#include <string.h>
#include "tinyasr.h"

/* Быстрые ядра процессора: медленные только тормозят расчёт (совет из tinyasr.h). */
static int pin_to_big_cores(void) {
    int cap[CPU_SETSIZE], n = 0, max = 0, big = 0;
    for (; n < CPU_SETSIZE; n++) {
        char path[64];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (f == NULL) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max) max = cap[n];
    }
    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < n; i++)
        if (max > 0 && cap[i] * 10 >= max * 9) { CPU_SET(i, &set); big++; }
    if (big > 0) sched_setaffinity(0, sizeof set, &set);
    return big;
}

static jlong fail(JNIEnv *env, const char *err) {
    jclass c = (*env)->FindClass(env, "java/io/IOException");
    if (c != NULL) (*env)->ThrowNew(env, c, err);
    return 0;
}

/* NewStringUTF ждёт другую кодировку, поэтому наружу идут байты UTF-8. */
static jbyteArray bytes(JNIEnv *env, const char *s) {
    if (s == NULL) return NULL;
    jsize n = (jsize) strlen(s);
    jbyteArray a = (*env)->NewByteArray(env, n);
    if (a != NULL) (*env)->SetByteArrayRegion(env, a, 0, n, (const jbyte *) s);
    return a;
}

JNIEXPORT jlong JNICALL Java_org_zebra_Speech_load(JNIEnv *env, jclass cls, jstring asr, jstring vad) {
    char err[512] = "tinyasr_load_file";
    const char *a = (*env)->GetStringUTFChars(env, asr, NULL), *v = (*env)->GetStringUTFChars(env, vad, NULL);
    tinyasr_models *m = a != NULL && v != NULL ? tinyasr_load_file(a, v, err, sizeof err) : NULL;
    if (a != NULL) (*env)->ReleaseStringUTFChars(env, asr, a);
    if (v != NULL) (*env)->ReleaseStringUTFChars(env, vad, v);
    if (m == NULL) return fail(env, err);
    int big = pin_to_big_cores();
    tinyasr_set_threads(m, big > 0 ? (big < 4 ? big : 4) : 1);
    return (jlong) m;
}

JNIEXPORT jlong JNICALL Java_org_zebra_Speech_open(JNIEnv *env, jclass cls, jlong m, jstring lang) {
    char err[512] = "tinyasr_session_new";
    const char *l = (*env)->GetStringUTFChars(env, lang, NULL);
    if (l == NULL) return 0;
    tinyasr_session *s = tinyasr_session_new((tinyasr_models *) m, l, NULL, 0, 0, err, sizeof err);
    (*env)->ReleaseStringUTFChars(env, lang, l);
    return s != NULL ? (jlong) s : fail(env, err);
}

JNIEXPORT jbyteArray JNICALL Java_org_zebra_Speech_push(JNIEnv *env, jclass cls, jlong s, jfloatArray pcm, jint n) {
    if (n < 0 || n > (*env)->GetArrayLength(env, pcm)) return NULL;
    jfloat *p = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (p == NULL) return NULL;
    const char *json = tinyasr_session_push((tinyasr_session *) s, p, (size_t) n);
    (*env)->ReleaseFloatArrayElements(env, pcm, p, JNI_ABORT);
    return bytes(env, json);
}

JNIEXPORT jbyteArray JNICALL Java_org_zebra_Speech_finish(JNIEnv *env, jclass cls, jlong s) {
    return bytes(env, tinyasr_session_finish((tinyasr_session *) s));
}

JNIEXPORT void JNICALL Java_org_zebra_Speech_close(JNIEnv *env, jclass cls, jlong m, jlong s) {
    tinyasr_session_free((tinyasr_session *) s);
    tinyasr_free((tinyasr_models *) m);
}
