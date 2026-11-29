import { describe, expect, it } from "vitest";
import { toSeekSafeMediaUrl } from "../mediaUrl";

describe("toSeekSafeMediaUrl", () => {
  it("inserts f_m4a transformation for Cloudinary MP3 audio URLs", () => {
    const input =
      "https://res.cloudinary.com/dgrjyts1r/video/upload/v1795871417/2e037805-db12-4c03-9451-87992c8e33d1_Cam39.mp3.mp3";
    expect(toSeekSafeMediaUrl(input)).toBe(
      "https://res.cloudinary.com/dgrjyts1r/video/upload/f_m4a/v1795871417/2e037805-db12-4c03-9451-87992c8e33d1_Cam39.mp3.mp3"
    );
  });

  it("is idempotent when a format transformation is already present", () => {
    const input =
      "https://res.cloudinary.com/dgrjyts1r/video/upload/f_m4a/v1795871417/sample.mp3";
    expect(toSeekSafeMediaUrl(input)).toBe(input);
  });

  it("leaves non-MP3 Cloudinary URLs unchanged", () => {
    const mp4 =
      "https://res.cloudinary.com/dgrjyts1r/video/upload/v1795871417/lesson.mp4";
    const m4a =
      "https://res.cloudinary.com/dgrjyts1r/video/upload/v1795871417/lesson.m4a";
    expect(toSeekSafeMediaUrl(mp4)).toBe(mp4);
    expect(toSeekSafeMediaUrl(m4a)).toBe(m4a);
  });

  it("leaves non-Cloudinary and YouTube URLs unchanged", () => {
    const yt = "https://www.youtube.com/watch?v=dQw4w9WgXcQ";
    const other = "https://example.com/audio.mp3";
    expect(toSeekSafeMediaUrl(yt)).toBe(yt);
    expect(toSeekSafeMediaUrl(other)).toBe(other);
  });

  it("handles undefined, empty, and invalid URLs safely", () => {
    expect(toSeekSafeMediaUrl(undefined)).toBeUndefined();
    expect(toSeekSafeMediaUrl("")).toBe("");
    expect(toSeekSafeMediaUrl("/local/audio.mp3")).toBe("/local/audio.mp3");
  });
});
