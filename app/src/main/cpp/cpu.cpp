#include <jni.h>
#include <sys/auxv.h>
#include <asm/hwcap.h>

extern "C" JNIEXPORT jboolean JNICALL
Java_com_amirhossein_jalaseyar_ai_WhisperTranscriber_fastArm(JNIEnv *, jclass) {
    const unsigned long features = HWCAP_ASIMDDP | HWCAP_ASIMDHP | HWCAP_FPHP;
    return (getauxval(AT_HWCAP) & features) == features;
}
