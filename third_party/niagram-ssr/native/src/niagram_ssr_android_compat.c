#include <stddef.h>
#include <stdint.h>
#include "niagram_ssr_core.h"
/** App-only SOCKS sockets follow ordinary OS/VPN routing. This must not be reused for an app-owned VPN/TUN. */
int protect_socket(int fd){return fd>=0?0:-1;}
/** No private stat socket or external observer is contacted. */
void traffic_status_update(uint64_t transmitted,uint64_t received){(void)transmitted;(void)received;}
void niagram_ssr_secret_zero(void *data,size_t length){volatile unsigned char *p=(volatile unsigned char*)data;while(length--)*p++=0;}
