const BASE_URL = "http://localhost:8080";

class ApiService {

    async get(url) {

        const response = await fetch(BASE_URL + url);

        if (!response.ok)
            throw new Error("GET Request Failed");

        return response.json();
    }

    async post(url, body) {

        const response = await fetch(BASE_URL + url, {

            method: "POST",

            headers: {
                "Content-Type": "application/json"
            },

            body: JSON.stringify(body)

        });

        if (!response.ok)
            throw new Error("POST Request Failed");

        return response.json();

    }

    async put(url, body) {

        const response = await fetch(BASE_URL + url, {

            method: "PUT",

            headers: {
                "Content-Type": "application/json"
            },

            body: JSON.stringify(body)

        });

        if (!response.ok)
            throw new Error("PUT Request Failed");

        return response.json();

    }

    async delete(url) {

        const response = await fetch(BASE_URL + url, {

            method: "DELETE"

        });

        if (!response.ok)
            throw new Error("DELETE Request Failed");

        return response;

    }

}

const api = new ApiService();