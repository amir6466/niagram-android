#include "dump_info.h"
#include <stddef.h>
/** No upstream profile, credential or destination text is sent to Android logs, stdout or a private log file. */
void set_app_name(const char *name){(void)name;}
const char *get_app_name(void){return "NiagramSSR";}
void set_dump_info_callback(void(*callback)(int,const char*,void*),void *scope){(void)callback;(void)scope;}
void gmt_time_now(char *out,size_t size){if(out&&size)out[0]=0;}
void localtime_now(char *out,size_t size){if(out&&size)out[0]=0;}
void pr_info(const char *format,...){(void)format;}
void pr_warn(const char *format,...){(void)format;}
void pr_err(const char *format,...){(void)format;}
