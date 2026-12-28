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
- (void)quit:(NSAppleEventDescriptor *)event reply:(NSAppleEventDescriptor *)reply {
    self.action(self.context, 3);
}
@end

void lm_status_activate(void) {
    [NSApp activateIgnoringOtherApps:YES];
}

void *lm_status_create(const char *icon, void *context, LMAction action) {
    LMStatus *status = [LMStatus new];
    status.context = context;
    status.action = action;
    status.item = [NSStatusBar.systemStatusBar statusItemWithLength:NSSquareStatusItemLength];
    NSStatusBarButton *button = status.item.button;
    NSData *png = [[NSData alloc] initWithBase64EncodedString:[NSString stringWithUTF8String:icon] options:0];
    NSImage *image = [[NSImage alloc] initWithData:png];
    // Bundled apps use the full-resolution ICNS. Bare development binaries have no bundle icon.
    if (![NSBundle.mainBundle objectForInfoDictionaryKey:@"CFBundleIconFile"]) {
        NSApp.applicationIconImage = [image copy];
    }
    image.size = NSMakeSize(18, 18);
    button.image = image;
    button.target = status;
    button.action = @selector(open:);
    [button sendActionOn:NSEventMaskLeftMouseUp | NSEventMaskRightMouseUp];
    [NSAppleEventManager.sharedAppleEventManager setEventHandler:status andSelector:@selector(reopen:reply:)
        forEventClass:kCoreEventClass andEventID:kAEReopenApplication];
    [NSAppleEventManager.sharedAppleEventManager setEventHandler:status andSelector:@selector(quit:reply:)
        forEventClass:kCoreEventClass andEventID:kAEQuitApplication];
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
    [NSAppleEventManager.sharedAppleEventManager removeEventHandlerForEventClass:kCoreEventClass
        andEventID:kAEQuitApplication];
    if (status.monitor) [NSEvent removeMonitor:status.monitor];
    if (status.item) [NSStatusBar.systemStatusBar removeStatusItem:status.item];
}

#import "media.m"
