export async function loadRuntimeConfig() {
    if (import.meta.env.DEV) {
        return {
            keycloakUrl:
                import.meta.env.VITE_KEYCLOAK_URL ||
                "http://localhost:8080",
            realm: "opspilot",
            clientId: "opspilot-ui",
        };
    }

    const response = await fetch(
        "/runtime-config.json",
        { cache: "no-store" }
    );

    if (!response.ok) {
        throw new Error(
            "Unable to load OpsPilot configuration"
        );
    }

    const config = await response.json();

    if (
        typeof config.keycloakUrl !== "string" ||
        config.realm !== "opspilot" ||
        config.clientId !== "opspilot-ui"
    ) {
        throw new Error("Invalid runtime configuration");
    }

    const url = new URL(config.keycloakUrl);

    const loopbackHost = (hostname) =>
        ["localhost", "127.0.0.1", "[::1]"]
            .includes(hostname);

    const localDevelopment =
        url.protocol === "http:" &&
        loopbackHost(url.hostname) &&
        loopbackHost(window.location.hostname);

    if (
        (!localDevelopment &&
            url.protocol !== "https:") ||
        url.username ||
        url.password ||
        url.search ||
        url.hash ||
        url.pathname !== "/"
    ) {
        throw new Error(
            "Invalid authentication server URL"
        );
    }

    return config;
}