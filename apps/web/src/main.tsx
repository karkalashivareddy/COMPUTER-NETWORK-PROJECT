import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { BrowserRouter } from "react-router-dom";

import { App } from "./App";
import { AuthProvider } from "./context/AuthContext";
import { StreamProvider } from "./context/StreamContext";
import "./styles/global.css";

const container = document.getElementById("root");
if (!container) throw new Error("Root element #root is missing from index.html");

createRoot(container).render(
  <StrictMode>
    <BrowserRouter>
      <AuthProvider>
        <StreamProvider>
          <App />
        </StreamProvider>
      </AuthProvider>
    </BrowserRouter>
  </StrictMode>,
);
