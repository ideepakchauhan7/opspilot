import { useState } from "react";
import { getAccessToken, logout } from "./auth";

export default function Step29Verification() {
    const [identity, setIdentity] = useState(null);
    const [error, setError] = useState("");

    async function verifyIdentity() {
        try {
            setError("");

            const token = await getAccessToken();

            const response = await fetch("/api/v1/identity/me", {
                headers: {
                    Authorization: `Bearer ${token}`
                }
            });

            if (!response.ok) {
                throw new Error(`Request failed: ${response.status}`);
            }

            setIdentity(await response.json());
        } catch (err) {
            setError(err.message);
        }
    }

    return (
        <main style={{
            maxWidth: 720,
            margin: "80px auto",
            fontFamily: "system-ui"
        }}>
            <h1>OpsPilot</h1>

            <p>Workspace and Identity Verification</p>

            <button onClick={verifyIdentity}>
                Verify authenticated identity
            </button>

            <button onClick={() => logout()}>
                Sign out
            </button>

            {identity && (
                <pre>
                    {JSON.stringify(identity, null, 2)}
                </pre>
            )}

            {error && <p role="alert">{error}</p>}
        </main>
    );
}