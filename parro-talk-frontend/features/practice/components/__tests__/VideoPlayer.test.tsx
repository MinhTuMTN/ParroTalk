import { describe, expect, it, vi } from "vitest";
import { fireEvent, render } from "@testing-library/react";
import VideoPlayer from "../VideoPlayer";
import { DEFAULT_USER_SETTINGS } from "@/features/settings/types";

vi.mock("@/features/settings/hooks/useUserSettings", () => ({
  useUserSettings: () => ({
    settings: { ...DEFAULT_USER_SETTINGS },
    updateSettings: vi.fn(),
  }),
}));

describe("VideoPlayer seek-safe Cloudinary audio", () => {
  it("uses f_m4a URL for Cloudinary MP3 and falls back to original src on media error", () => {
    const originalUrl =
      "https://res.cloudinary.com/dgrjyts1r/video/upload/v1795871417/2e037805-db12-4c03-9451-87992c8e33d1_Cam39.mp3.mp3";
    const expectedM4aUrl =
      "https://res.cloudinary.com/dgrjyts1r/video/upload/f_m4a/v1795871417/2e037805-db12-4c03-9451-87992c8e33d1_Cam39.mp3.mp3";

    const { container } = render(
      <VideoPlayer
        src={originalUrl}
        activeSegment={{ start: 272.16, end: 277.2, text: "Sure." }}
        isPlaying={false}
        setIsPlaying={vi.fn()}
      />
    );

    const video = container.querySelector("video");
    expect(video).not.toBeNull();
    expect(video?.getAttribute("src")).toBe(expectedM4aUrl);

    fireEvent.error(video!);
    expect(video?.getAttribute("src")).toBe(originalUrl);
  });
});
