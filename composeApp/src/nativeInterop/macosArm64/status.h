#pragma once
typedef void (*LMAction)(void *, int);
void *lm_status_create(const char *icon, void *context, LMAction action);
int lm_status_visible(void *handle);
void lm_status_activate(void);
void lm_status_tip(void *handle, const char *text);
void lm_status_close(void *handle);
