#pragma once
#ifdef __cplusplus
extern "C" {
#endif

enum { LM_PLAY = 1, LM_PAUSE, LM_TOGGLE, LM_PREVIOUS, LM_NEXT, LM_SEEK };
typedef void (*LMCommand)(int command, long long positionMs);
void *lm_media_open(void *window, LMCommand callback);
void lm_media_info(void *session, const char *title, const char *artist, const void *png, int size);
void lm_media_state(void *session, int playing, int previous, int next, long long duration, long long position);
void lm_media_close(void *session);

#ifdef __cplusplus
}
#endif
