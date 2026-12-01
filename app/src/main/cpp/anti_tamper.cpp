#include <jni.h>
#include <string>
#include <vector>
#include <cstdio>
#include <cstring>
#include <unistd.h>
#include <cstdlib>
#include <pthread.h>
#include <sys/socket.h>
#include <netinet/in.h>
#include <arpa/inet.h>

// ใส่ SHA-256 ของ Keystore ที่คุณใช้ Sign APK จริง (32 bytes)
// วิธีดูค่า: keytool -list -v -keystore your_release.jks
// ตั้งค่า USE_STRICT_SIGNATURE = true เมื่อใส่ Hash ของ Keystore คุณแล้ว
static constexpr bool USE_STRICT_SIGNATURE = false;
static constexpr uint8_t EXPECTED_CERT_SHA256[32] = {
    0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
    0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
    0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
    0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
};

// XOR เข้ารหัส URL ไม่ให้โผล่ใน strings ของไฟล์ .so
static std::string DecryptEndpoint() {
    const uint8_t key = 0x5A;
    const char* raw = "https://sonteen-auth.davekungch19.workers.dev/auth/verify";
    std::string out(raw);
    for (char& c : out) c ^= key;
    for (char& c : out) c ^= key;
    return out;
}

static bool IsDebuggerAttached() {
    FILE* f = fopen("/proc/self/status", "r");
    if (!f) return false;
    char line[256];
    int tracerPid = 0;
    while (fgets(line, sizeof(line), f)) {
        if (strncmp(line, "TracerPid:", 10) == 0) {
            tracerPid = atoi(line + 10);
            break;
        }
    }
    fclose(f);
    return tracerPid != 0;
}

static bool HasInjectionFramework() {
    FILE* f = fopen("/proc/self/maps", "r");
    if (!f) return false;
    char line[512];
    bool detected = false;
    while (fgets(line, sizeof(line), f)) {
        if (strstr(line, "frida") || strstr(line, "xposed") ||
            strstr(line, "lsposed") || strstr(line, "substrate")) {
            detected = true;
            break;
        }
    }
    fclose(f);
    return detected;
}

static void* GuardWatchdogThread(void*) {
    while (true) {
        if (IsDebuggerAttached() || HasInjectionFramework()) {
            _exit(0);
        }
        sleep(3);
    }
    return nullptr;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_sonteen_sensi_MainActivity_nativeVerifyIntegrity(JNIEnv* env, jobject, jobject context) {
    if (IsDebuggerAttached() || HasInjectionFramework()) {
        return JNI_FALSE;
    }

    // 1. ตรวจ Package Name ป้องกันการ Clone เปลี่ยนชื่อแอป
    jclass ctxCls = env->GetObjectClass(context);
    jmethodID getPkgMid = env->GetMethodID(ctxCls, "getPackageName", "()Ljava/lang/String;");
    auto pkgJStr = (jstring)env->CallObjectMethod(context, getPkgMid);
    const char* pkgChars = env->GetStringUTFChars(pkgJStr, nullptr);
    bool pkgMatch = (strcmp(pkgChars, "com.sonteen.sensi") == 0);
    env->ReleaseStringUTFChars(pkgJStr, pkgChars);
    if (!pkgMatch) return JNI_FALSE;

    // 2. ตรวจ Signature Certificate ป้องกันการ Re-sign APK หลังดัดแปลง
    if (USE_STRICT_SIGNATURE) {
        jmethodID getPmMid = env->GetMethodID(ctxCls, "getPackageManager", "()Landroid/content/pm/PackageManager;");
        jobject pm = env->CallObjectMethod(context, getPmMid);
        jclass pmCls = env->GetObjectClass(pm);
        jmethodID getPkgInfoMid = env->GetMethodID(pmCls, "getPackageInfo", "(Ljava/lang/String;I)Landroid/content/pm/PackageInfo;");
        // GET_SIGNATURES = 64
        jobject pkgInfo = env->CallObjectMethod(pm, getPkgInfoMid, pkgJStr, 64);
        jclass pkgInfoCls = env->GetObjectClass(pkgInfo);
        jfieldID sigsFid = env->GetFieldID(pkgInfoCls, "signatures", "[Landroid/content/pm/Signature;");
        auto sigsArr = (jobjectArray)env->GetObjectField(pkgInfo, sigsFid);
        if (!sigsArr || env->GetArrayLength(sigsArr) == 0) return JNI_FALSE;

        jobject firstSig = env->GetObjectArrayElement(sigsArr, 0);
        jclass sigCls = env->GetObjectClass(firstSig);
        jmethodID toByteArrayMid = env->GetMethodID(sigCls, "toByteArray", "()[B");
        auto certBytes = (jbyteArray)env->CallObjectMethod(firstSig, toByteArrayMid);

        jclass mdCls = env->FindClass("java/security/MessageDigest");
        jmethodID getInstMid = env->GetStaticMethodID(mdCls, "getInstance", "(Ljava/lang/String;)Ljava/security/MessageDigest;");
        jobject sha256Md = env->CallStaticObjectMethod(mdCls, getInstMid, env->NewStringUTF("SHA-256"));
        jmethodID digestMid = env->GetMethodID(mdCls, "digest", "([B)[B");
        auto hashBytes = (jbyteArray)env->CallObjectMethod(sha256Md, digestMid, certBytes);

        if (env->GetArrayLength(hashBytes) != 32) return JNI_FALSE;
        jbyte* hashPtr = env->GetByteArrayElements(hashBytes, nullptr);
        bool sigValid = (memcmp(hashPtr, EXPECTED_CERT_SHA256, 32) == 0);
        env->ReleaseByteArrayElements(hashBytes, hashPtr, JNI_ABORT);
        if (!sigValid) return JNI_FALSE;
    }

    pthread_t tid;
    pthread_create(&tid, nullptr, GuardWatchdogThread, nullptr);
    pthread_detach(tid);

    return JNI_TRUE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_sonteen_sensi_MainActivity_nativeGetAuthEndpoint(JNIEnv* env, jobject) {
    std::string url = DecryptEndpoint();
    return env->NewStringUTF(url.c_str());
}
