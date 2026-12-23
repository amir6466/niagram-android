#ifndef NIAGRAM_SSR_VALIDATION_H
#define NIAGRAM_SSR_VALIDATION_H
#include "niagram_ssr_api.h"
bool niagram_ssr_valid_text(struct niagram_ssr_bytes value,size_t maximum,bool empty);
bool niagram_ssr_valid_host(const char *value);
bool niagram_ssr_valid_protocol_param(const char *protocol,const char *param);
bool niagram_ssr_valid_obfs_param(const char *obfs,const char *param,const char *remote);
#endif
