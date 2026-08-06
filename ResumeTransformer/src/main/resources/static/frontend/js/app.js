/* ============================================
   Job Application Assistant
   app.js — shared utilities + navigation
============================================ */

// ------------------------------
// Base API URL (may be overridden from Settings)
// ------------------------------

let API_BASE = "http://localhost:8080";

// ------------------------------
// Sidebar Navigation
// ------------------------------

document.addEventListener("DOMContentLoaded", () => {

    const menuItems = document.querySelectorAll(".menu li");

    const pages = document.querySelectorAll(".page");

    const pageTitle = document.querySelector(".topbar h2");

    menuItems.forEach(item => {

        item.addEventListener("click", () => {

            menuItems.forEach(menu => menu.classList.remove("active"));

            item.classList.add("active");

            pages.forEach(page => page.classList.remove("active-page"));

            const pageName = item.getAttribute("data-page");

            const target = document.getElementById(pageName);

            if (target)
                target.classList.add("active-page");

            if (pageTitle)
                pageTitle.innerText = item.innerText.trim();

        });

    });

});

// -------------------------------------
// Common Fetch Function
// -------------------------------------

async function callApi(url, method = "GET", body = null) {

    try {

        const options = {
            method: method,
            headers: {
                "Content-Type": "application/json"
            }
        };

        if (body != null) {
            options.body = JSON.stringify(body);
        }

        const response = await fetch(API_BASE + url, options);

        if (!response.ok) {
            throw new Error("API Error");
        }

        if (response.status === 204)
            return null;

        return await response.json();

    } catch (error) {

        console.error(error);

        showToast("Something went wrong", "error");

    }

}

// =====================================
// Toast Notification
// =====================================

function showToast(message, type = "success") {

    const toast = document.createElement("div");

    toast.className = "toast";

    toast.innerHTML = message;

    if (type === "error")
        toast.style.background = "#dc2626";

    if (type === "success")
        toast.style.background = "#16a34a";

    document.body.appendChild(toast);

    setTimeout(() => {

        toast.classList.add("show");

    }, 100);

    setTimeout(() => {

        toast.remove();

    }, 3000);

}

// =====================================
// Dashboard Animation
// =====================================

window.addEventListener("load", () => {

    animateCards();

});

function animateCards() {

    const cards = document.querySelectorAll(".card");

    cards.forEach((card, index) => {

        card.style.opacity = "0";

        card.style.transform = "translateY(30px)";

        setTimeout(() => {

            card.style.transition = ".4s";

            card.style.opacity = "1";

            card.style.transform = "translateY(0px)";

        }, index * 150);

    });

}

// =====================================
// Loading Overlay
// =====================================

function showLoader() {

    if (document.getElementById("loader"))
        return;

    const loader = document.createElement("div");

    loader.id = "loader";

    loader.innerHTML = "<div class='spinner'></div>";

    document.body.appendChild(loader);

}

function hideLoader() {

    const loader = document.getElementById("loader");

    if (loader)
        loader.remove();

}

// =====================================
// Dark Mode
// =====================================

const toggleButton = document.getElementById("themeToggle");

if (toggleButton) {

    toggleButton.addEventListener("click", () => {

        document.body.classList.toggle("dark");

        localStorage.setItem(
            "theme",
            document.body.classList.contains("dark")
        );

    });

}

if (localStorage.getItem("theme") === "true") {

    document.body.classList.add("dark");

}

// =====================================
// Confirm Dialog
// =====================================

function confirmDelete(message) {

    return confirm(message);

}
