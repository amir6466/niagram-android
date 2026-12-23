#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "niagram_ssr_api.h"
#include "niagram_ssr_core.h"
static jlongArray snapshot_result(JNIEnv *env,int result,const struct niagram_ssr_snapshot *s){jlong values[7]={(jlong)result,(jlong)s->status,(jlong)s->error,(jlong)s->port,s->thread_finished?1:0,s->joined?1:0,s->clean?1:0};jlongArray array=(*env)->NewLongArray(env,7);if(array)(*env)->SetLongArrayRegion(env,array,0,7,values);return array;}
JNIEXPORT jlong JNICALL Java_org_telegram_messenger_niagram_ssr_NiagramSsrNative_startNative(JNIEnv *env,jclass type,jobjectArray fields,jint remote_port,jint local_port){
    static const size_t limits[9]={253,64,40,40,2048,40,2048,255,255};
    struct niagram_ssr_bytes bytes[9];struct niagram_ssr_options options;uint64_t id=0;int i;memset(bytes,0,sizeof(bytes));memset(&options,0,sizeof(options));(void)type;
    if(!fields||(*env)->GetArrayLength(env,fields)!=9||remote_port<1||remote_port>65535||local_port<1024||local_port>65535)return 0;
    for(i=0;i<9;i++){
        jbyteArray array=(jbyteArray)(*env)->GetObjectArrayElement(env,fields,i);jsize length;
        if(!array)goto done;length=(*env)->GetArrayLength(env,array);if(length<0||(size_t)length>limits[i]){(*env)->DeleteLocalRef(env,array);goto done;}
        bytes[i].length=(size_t)length;bytes[i].data=(uint8_t*)calloc((size_t)length+1,1);if(!bytes[i].data){(*env)->DeleteLocalRef(env,array);goto done;}
        if(length)(*env)->GetByteArrayRegion(env,array,0,length,(jbyte*)bytes[i].data);(*env)->DeleteLocalRef(env,array);if((*env)->ExceptionCheck(env))goto done;
    }
    options.host=bytes[0];options.password=bytes[1];options.method=bytes[2];options.protocol=bytes[3];options.protocol_param=bytes[4];options.obfs=bytes[5];options.obfs_param=bytes[6];options.local_username=bytes[7];options.local_password=bytes[8];options.remote_port=(uint16_t)remote_port;options.local_port=(uint16_t)local_port;id=niagram_ssr_start(&options);
done:
    for(i=0;i<9;i++)if(bytes[i].data){niagram_ssr_secret_zero((void*)bytes[i].data,bytes[i].length+1);free((void*)bytes[i].data);}return (jlong)id;
}
JNIEXPORT jlongArray JNICALL Java_org_telegram_messenger_niagram_ssr_NiagramSsrNative_statusNative(JNIEnv *env,jclass type,jlong id){struct niagram_ssr_snapshot snapshot;int result;(void)type;memset(&snapshot,0,sizeof(snapshot));result=niagram_ssr_snapshot((uint64_t)id,&snapshot);return snapshot_result(env,result,&snapshot);}
JNIEXPORT jlongArray JNICALL Java_org_telegram_messenger_niagram_ssr_NiagramSsrNative_awaitReadyNative(JNIEnv *env,jclass type,jlong id,jint timeout){struct niagram_ssr_snapshot snapshot;int result;(void)type;memset(&snapshot,0,sizeof(snapshot));if(timeout<0)timeout=0;result=niagram_ssr_await_ready((uint64_t)id,(unsigned int)timeout,&snapshot);return snapshot_result(env,result,&snapshot);}
JNIEXPORT jlongArray JNICALL Java_org_telegram_messenger_niagram_ssr_NiagramSsrNative_stopAwaitNative(JNIEnv *env,jclass type,jlong id,jint timeout){struct niagram_ssr_snapshot snapshot;int result;(void)type;memset(&snapshot,0,sizeof(snapshot));if(timeout<0)timeout=0;result=niagram_ssr_stop_and_await((uint64_t)id,(unsigned int)timeout,&snapshot);return snapshot_result(env,result,&snapshot);}
