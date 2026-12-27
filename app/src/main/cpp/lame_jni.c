// JNI bridge to LAME for com.pullclip.app.data.extract.LameEncoder: 16-bit PCM in, MP3 out.
#include <jni.h>
#include <stdint.h>
#include "lame.h"

JNIEXPORT jlong JNICALL
Java_com_pullclip_app_data_extract_LameEncoder_nativeInit(JNIEnv *env, jclass cls, jint sampleRate, jint channels, jint kbps, jint quality) {
    lame_t lame = lame_init();
    if (lame == NULL) return 0;
    lame_set_in_samplerate(lame, sampleRate);
    lame_set_num_channels(lame, channels);
    lame_set_mode(lame, channels == 1 ? MONO : JOINT_STEREO);
    lame_set_VBR(lame, vbr_off);
    lame_set_brate(lame, kbps);
    lame_set_quality(lame, quality);
    lame_set_bWriteVbrTag(lame, 0);
    lame_set_write_id3tag_automatic(lame, 0);
    if (lame_init_params(lame) < 0) {
        lame_close(lame);
        return 0;
    }
    return (jlong) (intptr_t) lame;
}

JNIEXPORT jint JNICALL
Java_com_pullclip_app_data_extract_LameEncoder_nativeEncode(JNIEnv *env, jclass cls, jlong handle, jshortArray pcm, jint frames, jbyteArray out) {
    lame_t lame = (lame_t) (intptr_t) handle;
    jshort *samples = (*env)->GetShortArrayElements(env, pcm, NULL);
    jbyte *mp3 = (*env)->GetByteArrayElements(env, out, NULL);
    jsize room = (*env)->GetArrayLength(env, out);
    int written = lame_get_num_channels(lame) == 2
        ? lame_encode_buffer_interleaved(lame, samples, frames, (unsigned char *) mp3, room)
        : lame_encode_buffer(lame, samples, NULL, frames, (unsigned char *) mp3, room);
    (*env)->ReleaseShortArrayElements(env, pcm, samples, JNI_ABORT);
    (*env)->ReleaseByteArrayElements(env, out, mp3, 0);
    return written;
}

JNIEXPORT jint JNICALL
Java_com_pullclip_app_data_extract_LameEncoder_nativeFlush(JNIEnv *env, jclass cls, jlong handle, jbyteArray out) {
    lame_t lame = (lame_t) (intptr_t) handle;
    jbyte *mp3 = (*env)->GetByteArrayElements(env, out, NULL);
    jsize room = (*env)->GetArrayLength(env, out);
    int written = lame_encode_flush(lame, (unsigned char *) mp3, room);
    (*env)->ReleaseByteArrayElements(env, out, mp3, 0);
    return written;
}

JNIEXPORT void JNICALL
Java_com_pullclip_app_data_extract_LameEncoder_nativeClose(JNIEnv *env, jclass cls, jlong handle) {
    lame_close((lame_t) (intptr_t) handle);
}
