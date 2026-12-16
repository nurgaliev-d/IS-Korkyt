async function prepareLogin() {
  const status = document.querySelector("#login-status");
  const parameters = new URLSearchParams(window.location.search);
  if (parameters.has("error")) {
    status.textContent = "Sign-in failed. Check your username and password.";
    status.classList.add("error");
  } else if (parameters.has("logout")) {
    status.textContent = "You signed out.";
  }
  try {
    const response = await fetch("/csrf", { cache: "no-store" });
    if (!response.ok) {
      throw new Error("Token request failed.");
    }
    const token = await response.json();
    const input = document.querySelector("#login-token");
    input.name = token.parameterName;
    input.value = token.token;
    document.querySelector("#sign-in").disabled = false;
  } catch {
    status.textContent = "Could not prepare sign-in. Reload the page to try again.";
    status.classList.add("error");
  }
}

prepareLogin();
