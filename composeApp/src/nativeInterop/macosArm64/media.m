#import <AppKit/AppKit.h>
#import <MediaPlayer/MediaPlayer.h>
#import "../media.h"

@interface LMMedia : NSObject
@property(nonatomic, strong) NSMutableDictionary *info;
@property(nonatomic, strong) NSMutableArray *bindings;
@property(nonatomic) LMCommand callback;
@end

@implementation LMMedia
- (void)bind:(MPRemoteCommand *)command code:(int)code {
    __weak LMMedia *owner = self;
    command.enabled = NO;
    id token = [command addTargetWithHandler:^MPRemoteCommandHandlerStatus(MPRemoteCommandEvent *event) {
        LMMedia *session = owner;
        if (!session) return MPRemoteCommandHandlerStatusCommandFailed;
        long long ms = 0;
        if (code == LM_SEEK)
            ms = (long long)([(MPChangePlaybackPositionCommandEvent *)event positionTime] * 1000);
        session.callback(code, ms);
        return MPRemoteCommandHandlerStatusSuccess;
    }];
    [self.bindings addObject:@[command, token]];
}
@end

void *lm_media_open(void *window, LMCommand callback) {
    LMMedia *session = [LMMedia new];
    session.bindings = [NSMutableArray array];
    session.callback = callback;
    MPRemoteCommandCenter *remote = MPRemoteCommandCenter.sharedCommandCenter;
    [session bind:remote.playCommand code:LM_PLAY];
    [session bind:remote.pauseCommand code:LM_PAUSE];
    [session bind:remote.togglePlayPauseCommand code:LM_TOGGLE];
    [session bind:remote.previousTrackCommand code:LM_PREVIOUS];
    [session bind:remote.nextTrackCommand code:LM_NEXT];
    [session bind:remote.changePlaybackPositionCommand code:LM_SEEK];
    return (__bridge_retained void *)session;
}

void lm_media_info(void *handle, const char *title, const char *artist, const void *png, int size) {
    LMMedia *session = (__bridge LMMedia *)handle;
    if (!title) {
        session.info = nil;
        for (NSArray *pair in session.bindings) [(MPRemoteCommand *)pair[0] setEnabled:NO];
        MPNowPlayingInfoCenter.defaultCenter.playbackState = MPNowPlayingPlaybackStateStopped;
        MPNowPlayingInfoCenter.defaultCenter.nowPlayingInfo = nil;
        return;
    }
    session.info = [@{ MPMediaItemPropertyTitle: [NSString stringWithUTF8String:title],
        MPMediaItemPropertyArtist: [NSString stringWithUTF8String:artist] } mutableCopy];
    if (png && size > 0) {
        NSImage *image = [[NSImage alloc] initWithData:[NSData dataWithBytes:png length:size]];
        if (image) session.info[MPMediaItemPropertyArtwork] =
            [[MPMediaItemArtwork alloc] initWithBoundsSize:image.size requestHandler:^NSImage *(CGSize size) {
                return image;
            }];
    }
}

void lm_media_state(void *handle, int playing, int previous, int next, long long duration, long long position) {
    LMMedia *session = (__bridge LMMedia *)handle;
    MPRemoteCommandCenter *remote = MPRemoteCommandCenter.sharedCommandCenter;
    remote.playCommand.enabled = !playing;
    remote.pauseCommand.enabled = playing;
    remote.togglePlayPauseCommand.enabled = YES;
    remote.previousTrackCommand.enabled = previous;
    remote.nextTrackCommand.enabled = next;
    remote.changePlaybackPositionCommand.enabled = duration > 0;
    session.info[MPMediaItemPropertyPlaybackDuration] = @(duration / 1000.0);
    session.info[MPNowPlayingInfoPropertyElapsedPlaybackTime] = @(position / 1000.0);
    session.info[MPNowPlayingInfoPropertyPlaybackRate] = @(playing ? 1.0 : 0.0);
    MPNowPlayingInfoCenter *center = MPNowPlayingInfoCenter.defaultCenter;
    center.nowPlayingInfo = session.info;
    center.playbackState = playing ? MPNowPlayingPlaybackStatePlaying : MPNowPlayingPlaybackStatePaused;
}

void lm_media_close(void *handle) {
    LMMedia *session = CFBridgingRelease(handle);
    lm_media_info(handle, NULL, NULL, NULL, 0);
    for (NSArray *pair in session.bindings) [(MPRemoteCommand *)pair[0] removeTarget:pair[1]];
}
