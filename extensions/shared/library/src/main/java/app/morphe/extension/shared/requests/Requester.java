package app.morphe.extension.shared.requests;

import app.morphe.extension.shared.Utils;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

public class Requester {
    private Requester() {
    }

    public static String get(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setRequestProperty("User-Agent", System.getProperty("http.agent")
                    + "; Morphe/" + Utils.getAppVersionName()
                    + " (" + Utils.getPatchesReleaseVersion() + ")");
            return parseString(connection);
        } finally {
            connection.disconnect();
        }
    }

    /**
     * Parse the {@link HttpURLConnection} response as a String, and closes the underlying InputStream.
     * This does not close the url connection.
     */
    public static String parseString(HttpURLConnection connection) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()))) {
            StringBuilder jsonBuilder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                jsonBuilder.append(line);
                jsonBuilder.append('\n');
            }
            return jsonBuilder.toString();
        }
    }
}