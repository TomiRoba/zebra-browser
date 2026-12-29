/* Мост между org.zebra.Speech и tinyasr. Каждый объект трогает только один поток. */
#define _GNU_SOURCE
#include <jni.h>
#include <sched.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "tinyasr.h"
#include "tinylid.h"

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

JNIEXPORT void JNICALL Java_org_zebra_Speech_close(JNIEnv *env, jclass cls, jlong s) {
    tinyasr_session_free((tinyasr_session *) s);
}

JNIEXPORT void JNICALL Java_org_zebra_Speech_free(JNIEnv *env, jclass cls, jlong m) {
    tinyasr_free((tinyasr_models *) m);
}

static uint8_t *read_file(JNIEnv *env, jstring name, size_t *size) {
    const char *path = (*env)->GetStringUTFChars(env, name, NULL);
    FILE *f = path != NULL ? fopen(path, "rb") : NULL;
    if (path != NULL) (*env)->ReleaseStringUTFChars(env, name, path);
    if (f == NULL) return NULL;
    uint8_t *data = NULL;
    fseek(f, 0, SEEK_END);
    long n = ftell(f);
    rewind(f);
    if (n > 0 && (data = malloc((size_t) n)) != NULL && fread(data, 1, (size_t) n, f) != (size_t) n) {
        free(data);
        data = NULL;
    }
    fclose(f);
    *size = data != NULL ? (size_t) n : 0;
    return data;
}

JNIEXPORT jlong JNICALL Java_org_zebra_Speech_loadGuess(JNIEnv *env, jclass cls, jstring model, jstring vad) {
    size_t n = 0, k = 0;
    uint8_t *a = read_file(env, model, &n), *b = read_file(env, vad, &k);
    TinylidModel *m = a != NULL && b != NULL ? tinylid_load(a, n) : NULL;
    if (m != NULL && tinylid_set_vad(m, b, k) != 0) {
        tinylid_free(m);
        m = NULL;
    }
    free(a);
    free(b);
    if (m == NULL) return fail(env, "tinylid_load");
    tinylid_set_threads(m, 2);
    return (jlong) m;
}

/* Точный режим для обрывков короче полутора секунд: дольше (около 0,5 с), зато ошибается реже. */
static void guess_exact(const TinylidModel *m, const float *speech, size_t n, const char *langs, char *lang, size_t size, float *p) {
    uint32_t count = tinylid_num_languages(m);
    float *probs = malloc(count * sizeof(float)), best = -1;
    if (probs != NULL && tinylid_predict_parallel(m, speech, n, 16000, 1, probs) == 0 && tinylid_restrict(m, probs, langs, probs) == 0) {
        for (const char *at = langs; *at != 0;) {
            size_t whole = strcspn(at, ","), base = strcspn(at, ",-");
            for (uint32_t i = 0; i < count; i++) {
                const char *code = tinylid_language(m, i);
                if (strlen(code) == base && strncmp(code, at, base) == 0 && probs[i] > best && whole < size) {
                    best = *p = probs[i];
                    memcpy(lang, at, whole);
                    lang[whole] = 0;
                }
            }
            at += whole + (at[whole] == ',');
        }
    }
    free(probs);
}

/* Язык из списка langs; out: уверенность и сколько секунд речи услышано. NULL, если речи нет. */
JNIEXPORT jstring JNICALL Java_org_zebra_Speech_guess(JNIEnv *env, jclass cls, jlong m, jfloatArray pcm, jint n, jstring langs,
                                                      jfloatArray out, jboolean exact) {
    if (n <= 0 || n > (*env)->GetArrayLength(env, pcm)) return NULL;
    char lang[32] = "";
    float result[2] = {0, 0};
    float *speech = malloc((size_t) n * sizeof(float));
    jfloat *p = (*env)->GetFloatArrayElements(env, pcm, NULL);
    const char *l = (*env)->GetStringUTFChars(env, langs, NULL);
    if (speech != NULL && p != NULL && l != NULL) {
        int64_t k = tinylid_speech((TinylidModel *) m, p, (size_t) n, speech);
        if (k > 0) {
            result[1] = (float) k / 16000;
            if (exact) guess_exact((TinylidModel *) m, speech, (size_t) k, l, lang, sizeof lang, &result[0]);
            else tinylid_detect((TinylidModel *) m, speech, (size_t) k, l, lang, sizeof lang, &result[0]);
        }
    }
    if (l != NULL) (*env)->ReleaseStringUTFChars(env, langs, l);
    if (p != NULL) (*env)->ReleaseFloatArrayElements(env, pcm, p, JNI_ABORT);
    free(speech);
    (*env)->SetFloatArrayRegion(env, out, 0, 2, result);
    return lang[0] != 0 ? (*env)->NewStringUTF(env, lang) : NULL;
}

JNIEXPORT void JNICALL Java_org_zebra_Speech_freeGuess(JNIEnv *env, jclass cls, jlong m) {
    tinylid_free((TinylidModel *) m);
}
