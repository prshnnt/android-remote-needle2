#include <jni.h>
#include <android/asset_manager.h>
#include <android/asset_manager_jni.h>
#include <android/log.h>
#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>
#include "cactus.h"

#define LOG_TAG "NeedleJNI"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

#define OUT_BUFFER_CAPACITY (64 * 1024)

static void* mapped_base = NULL;
static size_t mapped_len = 0;
static unsigned char* heap_buf = NULL;
static int is_loaded = 0;

static char* last_system_prompt = NULL;
static char* last_tools_json = NULL;
static int is_initialized = 0;

static int str_equals(const char* a, const char* b) {
    if (a == NULL && b == NULL) return 1;
    if (a == NULL || b == NULL) return 0;
    return strcmp(a, b) == 0;
}

static char* dup_str(const char* s) {
    if (s == NULL) return NULL;
    size_t len = strlen(s) + 1;
    char* copy = (char*)malloc(len);
    if (copy != NULL) {
        memcpy(copy, s, len);
    }
    return copy;
}

static void configure_threads(void) {
    long cores = sysconf(_SC_NPROCESSORS_ONLN);
    int threads = 4;
    if (cores >= 2 && cores <= 6) {
        threads = (int)cores;
    } else if (cores > 6) {
        threads = 4;
    } else if (cores == 1) {
        threads = 1;
    }
    cactus_set_threads(threads);
}

static jstring finish_load(JNIEnv* env, const unsigned char* data, unsigned long long size) {
    configure_threads();
    int rc = cactus_load(data, size);
    int models = cactus_models();
    if (rc < 0 || (models & CACTUS_TEXT) == 0) {
        const char* err = cactus_last_error();
        char msg[512];
        snprintf(msg, sizeof(msg), "cactus_load failed (rc=%d, models=%d): %s",
                 rc, models, (err && err[0]) ? err : "unknown error");
        LOGE("%s", msg);
        return (*env)->NewStringUTF(env, msg);
    }
    is_loaded = 1;
    is_initialized = 0;
    LOGI("Loaded needle model (%llu bytes, models=%d)", size, models);
    return NULL;
}

JNIEXPORT jstring JNICALL
Java_com_example_remote_engine_NeedleNative_nativeLoadFromAsset(
    JNIEnv* env,
    jobject thiz,
    jobject jAssetManager,
    jstring jAssetName
) {
    (void)thiz;
    if (is_loaded) return NULL;

    if (!jAssetManager || !jAssetName) {
        return (*env)->NewStringUTF(env, "Missing asset manager or asset name");
    }

    AAssetManager* mgr = AAssetManager_fromJava(env, jAssetManager);
    if (!mgr) {
        return (*env)->NewStringUTF(env, "Could not obtain native AssetManager");
    }

    const char* asset_name = (*env)->GetStringUTFChars(env, jAssetName, NULL);
    AAsset* asset = AAssetManager_open(mgr, asset_name, AASSET_MODE_UNKNOWN);
    (*env)->ReleaseStringUTFChars(env, jAssetName, asset_name);

    if (!asset) {
        return (*env)->NewStringUTF(env, "Bundled model asset not found");
    }

    off_t start = 0;
    off_t length = 0;
    int fd = AAsset_openFileDescriptor(asset, &start, &length);
    if (fd >= 0 && length > 0) {
        long page_size = sysconf(_SC_PAGESIZE);
        if (page_size <= 0) page_size = 4096;
        off_t aligned_offset = start & ~(page_size - 1);
        off_t delta = start - aligned_offset;
        size_t total_map = (size_t)length + (size_t)delta;

        void* base = mmap(NULL, total_map, PROT_READ, MAP_PRIVATE, fd, aligned_offset);
        close(fd);
        AAsset_close(asset);

        if (base != MAP_FAILED) {
            mapped_base = base;
            mapped_len = total_map;
            return finish_load(env, (const unsigned char*)base + delta, (unsigned long long)length);
        }
        return (*env)->NewStringUTF(env, "mmap failed for bundled model asset");
    }

    // Fallback: compressed asset, read into heap buffer.
    off_t total = AAsset_getLength(asset);
    if (total <= 0) {
        AAsset_close(asset);
        return (*env)->NewStringUTF(env, "Bundled model asset is empty");
    }

    unsigned char* buf = (unsigned char*)malloc((size_t)total);
    if (!buf) {
        AAsset_close(asset);
        return (*env)->NewStringUTF(env, "Out of memory loading model asset");
    }

    size_t read_total = 0;
    while (read_total < (size_t)total) {
        int r = AAsset_read(asset, buf + read_total, (size_t)total - read_total);
        if (r <= 0) break;
        read_total += (size_t)r;
    }
    AAsset_close(asset);

    if (read_total != (size_t)total) {
        free(buf);
        return (*env)->NewStringUTF(env, "Incomplete read of bundled model asset");
    }

    heap_buf = buf;
    return finish_load(env, buf, (unsigned long long)total);
}

JNIEXPORT jstring JNICALL
Java_com_example_remote_engine_NeedleNative_nativeLoadFromFile(
    JNIEnv* env,
    jobject thiz,
    jstring jPath
) {
    (void)thiz;
    if (is_loaded) return NULL;
    if (!jPath) return (*env)->NewStringUTF(env, "Missing model path");

    const char* path = (*env)->GetStringUTFChars(env, jPath, NULL);
    int fd = open(path, O_RDONLY);
    (*env)->ReleaseStringUTFChars(env, jPath, path);

    if (fd < 0) {
        return (*env)->NewStringUTF(env, "Could not open model file");
    }

    struct stat st;
    if (fstat(fd, &st) != 0 || st.st_size <= 0) {
        close(fd);
        return (*env)->NewStringUTF(env, "Invalid model file size");
    }

    void* base = mmap(NULL, (size_t)st.st_size, PROT_READ, MAP_PRIVATE, fd, 0);
    close(fd);
    if (base == MAP_FAILED) {
        return (*env)->NewStringUTF(env, "mmap failed for model file");
    }

    mapped_base = base;
    mapped_len = (size_t)st.st_size;
    return finish_load(env, (const unsigned char*)base, (unsigned long long)st.st_size);
}

JNIEXPORT jstring JNICALL
Java_com_example_remote_engine_NeedleNative_nativeInfer(
    JNIEnv* env,
    jobject thiz,
    jstring jSystemPrompt,
    jstring jToolsJson,
    jstring jToolIndexPath,
    jstring jPrompt,
    jint maxNewTokens
) {
    (void)thiz;

    if (!is_loaded) {
        return (*env)->NewStringUTF(env, "{\"success\":false,\"error\":\"Needle model is not loaded\"}");
    }

    const char* system_prompt = jSystemPrompt ? (*env)->GetStringUTFChars(env, jSystemPrompt, NULL) : "";
    const char* tools_json = jToolsJson ? (*env)->GetStringUTFChars(env, jToolsJson, NULL) : "[]";
    const char* tool_index_path = jToolIndexPath ? (*env)->GetStringUTFChars(env, jToolIndexPath, NULL) : NULL;
    const char* prompt = jPrompt ? (*env)->GetStringUTFChars(env, jPrompt, NULL) : "";

    char* out = (char*)calloc(1, OUT_BUFFER_CAPACITY);
    jstring result = NULL;

    if (out == NULL) {
        result = (*env)->NewStringUTF(env, "{\"success\":false,\"error\":\"Out of memory allocating output buffer\"}");
        goto cleanup;
    }

    int needs_init = !is_initialized ||
        !str_equals(last_system_prompt, system_prompt) ||
        !str_equals(last_tools_json, tools_json);

    if (needs_init) {
        int init_rc = cactus_init(system_prompt, tools_json, tool_index_path);
        if (init_rc < 0) {
            const char* err = cactus_last_error();
            snprintf(out, OUT_BUFFER_CAPACITY,
                     "{\"success\":false,\"error\":\"cactus_init failed (%d): %s\"}",
                     init_rc, (err && err[0]) ? err : "unknown");
            result = (*env)->NewStringUTF(env, out);
            goto cleanup;
        }
        free(last_system_prompt);
        free(last_tools_json);
        last_system_prompt = dup_str(system_prompt);
        last_tools_json = dup_str(tools_json);
        is_initialized = 1;
    } else {
        cactus_reset();
    }

    int rc = cactus_complete(prompt, NULL, 0, (int)maxNewTokens, out, OUT_BUFFER_CAPACITY);
    if (rc < 0 && out[0] == '\0') {
        const char* err = cactus_last_error();
        snprintf(out, OUT_BUFFER_CAPACITY,
                 "{\"success\":false,\"error\":\"cactus_complete failed (%d): %s\"}",
                 rc, (err && err[0]) ? err : "unknown");
    }

    result = (*env)->NewStringUTF(env, out);

cleanup:
    free(out);
    if (jSystemPrompt && system_prompt) (*env)->ReleaseStringUTFChars(env, jSystemPrompt, system_prompt);
    if (jToolsJson && tools_json) (*env)->ReleaseStringUTFChars(env, jToolsJson, tools_json);
    if (jToolIndexPath && tool_index_path) (*env)->ReleaseStringUTFChars(env, jToolIndexPath, tool_index_path);
    if (jPrompt && prompt) (*env)->ReleaseStringUTFChars(env, jPrompt, prompt);
    return result;
}
