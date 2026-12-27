import React from "react";
import ReactDOM from "react-dom/client";

import { initializeAuth } from "./auth";

import App from "./App";
import "./styles.css";

const root = ReactDOM.createRoot(
    document.getElementById("root")
);

async function bootstrap() {
    try {
        await initializeAuth();

        root.render(
            <React.StrictMode>
                <App />
            </React.StrictMode>
        );
    } catch (error) {
        root.render(
            <div>
                <h2>OpsPilot startup failed</h2>
                <p>{error.message}</p>
            </div>
        );
    }
}

bootstrap();