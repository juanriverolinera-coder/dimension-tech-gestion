import React from "react";
import ReactDOM from "react-dom/client";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { AuthProvider } from "./auth/AuthContext";
import App from "./App";
import { BrandingProvider } from "./features/branding/Branding";
import { canShowDemo } from "./demoAccess";
import { DemoPreview } from "./features/demo/DemoPreview";
import "./styles.css";
import "./design-system.css";
import "./features/branding/branding.css";

const queryClient = new QueryClient({
  defaultOptions: { queries: { retry: 1, refetchOnWindowFocus: false } }
});

const isDemo = canShowDemo(import.meta.env.DEV, window.location.search);

ReactDOM.createRoot(document.getElementById("root")!).render(
  <React.StrictMode>
    <QueryClientProvider client={queryClient}>
      {isDemo ? <DemoPreview /> : <BrandingProvider><AuthProvider><App /></AuthProvider></BrandingProvider>}
    </QueryClientProvider>
  </React.StrictMode>
);
