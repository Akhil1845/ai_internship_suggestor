
const API_BASE = "http://localhost:8089/api/students";
const CSRF_URL = "http://localhost:8089/api/csrf";

const resetForm = document.getElementById("reset-form");
const newPassword = document.getElementById("new-password");
const confirmPassword = document.getElementById("confirm-password");
const resetButton = document.getElementById("reset-button");
const message = document.getElementById("message");

const urlParams = new URLSearchParams(window.location.search);
const token = urlParams.get("token");

// Read the XSRF-TOKEN cookie
function getCookie(name) {
    const cookies = document.cookie.split(";");

    for (let cookie of cookies) {
        cookie = cookie.trim();

        if (cookie.startsWith(name + "=")) {
            return decodeURIComponent(cookie.substring(name.length + 1));
        }
    }

    return null;
}

// Get CSRF token
async function getCsrfToken() {
    const response = await fetch(CSRF_URL, {
        method: "GET",
        credentials: "include"
    });

    if (!response.ok) {
        throw new Error("Unable to obtain security token.");
    }

    await response.json();

    const csrfToken = getCookie("XSRF-TOKEN");

    if (!csrfToken) {
        throw new Error("Security token not found. Please refresh the page.");
    }

    return csrfToken;
}

// Display message
function showMessage(text, success) {
    message.textContent = text;
    message.style.color = success ? "#65d69a" : "#ff7777";
}

// Check reset token
if (!token) {
    resetButton.disabled = true;
    showMessage(
        "Invalid reset link. Please request a new password reset link.",
        false
    );
}

// Submit password
resetForm.addEventListener("submit", async function (event) {
    event.preventDefault();

    const password = newPassword.value;
    const confirm = confirmPassword.value;

    if (!token) {
        showMessage("Invalid reset link. Please request a new one.", false);
        return;
    }

    if (password.length < 8) {
        showMessage("Password must contain at least 8 characters.", false);
        return;
    }

    if (password !== confirm) {
        showMessage("Passwords do not match.", false);
        return;
    }

    resetButton.disabled = true;
    resetButton.textContent = "Resetting...";
    showMessage("", false);

    try {
        const csrfToken = await getCsrfToken();

        const response = await fetch(`${API_BASE}/reset-password`, {
            method: "POST",
            credentials: "include",
            headers: {
                "Content-Type": "application/json",
                "X-XSRF-TOKEN": csrfToken
            },
            body: JSON.stringify({
                token: token,
                newPassword: password
            })
        });

        const result = await response.text();

        if (response.ok) {
            showMessage(
                "Password reset successfully! You can now log in with your new password.",
                true
            );

            resetForm.reset();
            resetButton.textContent = "Password Reset Successful";
        } else {
            console.error("Reset failed:", response.status, result);

            showMessage(
                result || "Password reset failed. Please request a new link.",
                false
            );

            resetButton.disabled = false;
            resetButton.textContent = "Reset Password";
        }

    } catch (error) {
        console.error("Password reset error:", error);

        showMessage(error.message, false);

        resetButton.disabled = false;
        resetButton.textContent = "Reset Password";
    }
});
