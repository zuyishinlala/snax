import { useEffect, useState } from "react";

/** Asks again a while after each answer, so a slow exchange never has several requests waiting. */
export function usePolling<T>(ask: () => Promise<T>, everyMillis: number, key: string) {
  const [answer, setAnswer] = useState<{ key: string; data: T }>();
  const [failing, setFailing] = useState(false);

  useEffect(() => {
    let stopped = false;
    let timer: number | undefined;

    async function next() {
      try {
        const data = await ask();
        if (!stopped) {
          setAnswer({ key, data });
          setFailing(false);
        }
      } catch {
        if (!stopped) {
          setFailing(true);
        }
      }
      if (!stopped) {
        timer = window.setTimeout(next, everyMillis);
      }
    }

    next();
    return () => {
      stopped = true;
      window.clearTimeout(timer);
    };
    // `key` says when the question changes. `ask` is a new function on every render.
  }, [key, everyMillis]);

  return { data: answer?.data, isFor: answer?.key, failing };
}
