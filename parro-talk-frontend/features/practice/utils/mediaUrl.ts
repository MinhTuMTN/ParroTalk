const CLOUDINARY_UPLOAD_SEGMENT = "/video/upload/";

/**
 * Converts a Cloudinary MP3 URL to an on-the-fly M4A (AAC/MP4) URL so browsers
 * can seek frame-accurately using the MP4 sample table instead of drifting on
 * CBR/VBR MP3 files that lack Xing/Info headers.
 */
export function toSeekSafeMediaUrl(src?: string): string | undefined {
  if (!src) return src;

  try {
    const url = new URL(src);
    if (url.hostname !== "res.cloudinary.com") return src;
    if (!url.pathname.toLowerCase().endsWith(".mp3")) return src;

    const uploadIdx = url.pathname.indexOf(CLOUDINARY_UPLOAD_SEGMENT);
    if (uploadIdx === -1) return src;

    const afterUpload = url.pathname.slice(uploadIdx + CLOUDINARY_UPLOAD_SEGMENT.length);
    if (/^(?:[^/]*,)?f_[^/,]+/.test(afterUpload)) return src;

    url.pathname =
      url.pathname.slice(0, uploadIdx + CLOUDINARY_UPLOAD_SEGMENT.length) +
      "f_m4a/" +
      afterUpload;
    return url.toString();
  } catch {
    return src;
  }
}
