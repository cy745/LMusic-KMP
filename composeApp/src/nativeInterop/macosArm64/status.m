#import <AppKit/AppKit.h>
#import <CoreServices/CoreServices.h>
#import "status.h"

@interface LMStatus : NSObject
@property(nonatomic, strong) NSStatusItem *item;
@property(nonatomic, strong) id monitor;
@property(nonatomic) LMAction action;
@property(nonatomic) void *context;
@end

@implementation LMStatus
- (void)open:(id)sender {
    lm_status_activate();
    self.action(self.context, 1);
}
- (void)reopen:(NSAppleEventDescriptor *)event reply:(NSAppleEventDescriptor *)reply {
    self.action(self.context, 2);
}
@end

void lm_status_activate(void) {
    [NSApp activateIgnoringOtherApps:YES];
}

void *lm_status_create(void *context, LMAction action) {
    LMStatus *status = [LMStatus new];
    status.context = context;
    status.action = action;
    status.item = [NSStatusBar.systemStatusBar statusItemWithLength:NSSquareStatusItemLength];
    NSStatusBarButton *button = status.item.button;
    NSImage *image = [NSApp.applicationIconImage copy];
    image.size = NSMakeSize(18, 18);
    button.image = image;
    button.target = status;
    button.action = @selector(open:);
    [button sendActionOn:NSEventMaskLeftMouseUp | NSEventMaskRightMouseUp];
    [NSAppleEventManager.sharedAppleEventManager setEventHandler:status andSelector:@selector(reopen:reply:)
        forEventClass:kCoreEventClass andEventID:kAEReopenApplication];
    status.monitor = [NSEvent addLocalMonitorForEventsMatchingMask:NSEventMaskKeyDown handler:^NSEvent *(NSEvent *event) {
        if ((event.modifierFlags & NSEventModifierFlagDeviceIndependentFlagsMask) == NSEventModifierFlagCommand &&
            [event.charactersIgnoringModifiers isEqualToString:@"q"]) {
            action(context, 3);
            return nil;
        }
        return event;
    }];
    return (__bridge_retained void *)status;
}

int lm_status_visible(void *handle) {
    return ((__bridge LMStatus *)handle).item.visible;
}

void lm_status_tip(void *handle, const char *text) {
    ((__bridge LMStatus *)handle).item.button.toolTip = [NSString stringWithUTF8String:text];
}

void lm_status_close(void *handle) {
    LMStatus *status = CFBridgingRelease(handle);
    [NSAppleEventManager.sharedAppleEventManager removeEventHandlerForEventClass:kCoreEventClass
        andEventID:kAEReopenApplication];
    if (status.monitor) [NSEvent removeMonitor:status.monitor];
    if (status.item) [NSStatusBar.systemStatusBar removeStatusItem:status.item];
}

#import "media.m"
