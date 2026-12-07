import React from "react";
import ReactDOM from "react-dom/client";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { AuthProvider } from "./auth/AuthContext";
import App from "./App";
import { DemoPreview } from "./features/demo/DemoPreview";
import "./styles.css";
import "./design-system.css";

const queryClient = new QueryClient({
  defaultOptions: { queries: { retry: 1, refetchOnWindowFocus: false } }
});

const isDemo = import.meta.env.DEV && new URLSearchParams(window.location.search).get("demo") === "1";

ReactDOM.createRoot(document.getElementById("root")!).render(
  <React.StrictMode>
    <QueryClientProvider client={queryClient}>
      {isDemo ? <DemoPreview /> : <AuthProvider><App /></AuthProvider>}
    </QueryClientProvider>
  </React.StrictMode>
);
