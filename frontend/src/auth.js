import Keycloak from "keycloak-js";
import { loadRuntimeConfig } from "./runtimeConfig";

export let keycloak;

export async function initializeAuth() {
    const config = await loadRuntimeConfig();

    keycloak = new Keycloak({
        url: config.keycloakUrl,
        realm: config.realm,
        clientId: config.clientId,
    });

    return keycloak.init({
        onLoad: "login-required",
        pkceMethod: "S256",
        checkLoginIframe: false,
        redirectUri: `${window.location.origin}/`,
    });
}
export async function getAccessToken() {
    if (!keycloak?.authenticated) {
        throw new Error("Sign in required");
    }

    await keycloak.updateToken(30);
    if (!keycloak.token) {
        throw new Error("Access token unavailable");
    }
    return keycloak.token;
}

export function logout() {
    return keycloak.logout({ redirectUri: `${window.location.origin}/` });
}