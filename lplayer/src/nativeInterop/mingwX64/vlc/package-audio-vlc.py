"""Package the LMusic Windows x64 VLC 3.0.21 audio runtime. Run with Windows Python 3."""
import argparse
import os
import shutil
import subprocess
import tarfile
import tempfile
from pathlib import Path

# Keep containers that can carry audio (including MP4, Matroska and HLS).
# avcodec is one prebuilt DLL shared by several audio and video formats.
PLUGINS = {
    "access": "filesystem access_imem imem http https tcp udp ftp smb sftp cdda rtp sdp live555 access_mms access_realrtsp",
    "audio_filter": "audio_format gain equalizer compressor mad normvol param_eq remap samplerate scaletempo scaletempo_pitch simple_channel_mixer trivial_channel_mixer ugly_resampler speex_resampler mono stereo_widen headphone_channel_mixer dolby_surround_decoder tospdif",
    "audio_mixer": "float_mixer integer_mixer",
    "audio_output": "amem mmdevice wasapi directsound waveout",
    "codec": "a52 adpcm aes3 araw avcodec dca faad flac g711 lpcm mpg123 opus spdif speex vorbis",
    "demux": "adaptive aiff asf au avi caf es flacsys mkv mp4 mpc ogg playlist ps rawaud real ts tta voc wav xa",
    "packetizer": "packetizer_a52 packetizer_copy packetizer_dts packetizer_flac packetizer_mlp packetizer_mpeg4audio packetizer_mpegaudio",
    "stream_filter": "cache_block cache_read hds inflate prefetch skiptags",
    "keystore": "file_keystore memory_keystore",
    "misc": "gnutls xml",
    "logger": "console_logger",
}

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--vlc", type=Path, required=True, help="LMusic full Windows vlc directory with compressed DLLs")
    parser.add_argument("--sdk", type=Path, required=True, help="Matching upstream Windows distribution with vlc-cache-gen.exe and license files")
    parser.add_argument("--output", type=Path, required=True, help="Destination .tar.gz")
    args = parser.parse_args()
    args.output.parent.mkdir(parents=True, exist_ok=True)
    members = [Path("libvlc.dll"), Path("libvlccore.dll")]
    for group, names in PLUGINS.items():
        members.extend(Path("plugins", group, f"lib{name}_plugin.dll") for name in names.split())
    with tempfile.TemporaryDirectory(dir=args.output.parent) as temp:
        root = Path(temp).resolve() / "vlc"
        for rel in members:
            target = root / rel
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(args.vlc / rel, target)
            # Preserve whole-second times on extraction so VLC accepts plugins.dat.
            timestamp = int(target.stat().st_mtime)
            os.utime(target, (timestamp, timestamp))
        for name in ("COPYING.txt", "AUTHORS.txt", "vlc-cache-gen.exe"):
            shutil.copy2(args.sdk / name, root / name)
        subprocess.run([str(root / "vlc-cache-gen.exe"), str(root / "plugins")], cwd=root, check=True)
        (root / "vlc-cache-gen.exe").unlink()
        if not (root / "plugins/plugins.dat").stat().st_size:
            raise RuntimeError("VLC generated an empty plugin index")
        packed = root.parent / "runtime.tar.gz"
        with tarfile.open(packed, "w:gz", compresslevel=9) as archive:
            archive.add(root, arcname="vlc")
        os.replace(packed, args.output)
        print(f"{len(members)} DLLs, {sum(p.stat().st_size for p in root.rglob('*') if p.is_file()) / 2**20:.2f} MiB installed, {args.output.stat().st_size / 2**20:.2f} MiB archive")

if __name__ == "__main__":
    main()
