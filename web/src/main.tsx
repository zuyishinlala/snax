import "@fontsource/open-sans/latin-400.css";
import "@fontsource/open-sans/latin-600.css";
import "@fontsource/open-sans/latin-700.css";
import "@salt-ds/theme/index.css";
import "@salt-ds/theme/css/theme-next.css";
import "./styles.css";
import { SaltProviderNext } from "@salt-ds/core";
import { StrictMode, useEffect, useState } from "react";
import { createRoot } from "react-dom/client";
import { App } from "./App";

const dark = window.matchMedia("(prefers-color-scheme: dark)");

function Root() {
  const [mode, setMode] = useState(dark.matches ? "dark" : "light");
  useEffect(() => {
    const follow = () => setMode(dark.matches ? "dark" : "light");
    dark.addEventListener("change", follow);
    return () => dark.removeEventListener("change", follow);
  }, []);
  return (
    <SaltProviderNext mode={mode as "light" | "dark"} density="medium" accent="teal" corner="rounded" applyClassesTo="root">
      <App />
    </SaltProviderNext>
  );
}

createRoot(document.getElementById("root") as HTMLElement).render(
  <StrictMode>
    <Root />
  </StrictMode>,
);
