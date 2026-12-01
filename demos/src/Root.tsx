import { Composition } from "remotion";
import { CLIPS, ExerciseClip } from "./ExerciseClip";

export const FPS = 30;

export const RemotionRoot: React.FC = () => {
  return (
    <>
      {CLIPS.map((c) => (
        <Composition
          key={c.id}
          id={c.id}
          component={ExerciseClip}
          durationInFrames={(c.tempo ?? 4) * FPS * (c.alt ? 2 : 1)}
          fps={FPS}
          width={720}
          height={720}
          defaultProps={{ clipId: c.id }}
        />
      ))}
    </>
  );
};
