package io.github.lqb9.sidekicktool.resolver;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class ResolvedFeature {
    private final String featureId;
    private final Map<String, ResolvedMethod> methods;
    private final List<String> evidence;

    public ResolvedFeature(
            String featureId,
            Map<String, ResolvedMethod> methods,
            List<String> evidence) {
        this.featureId = featureId;
        this.methods = Collections.unmodifiableMap(new LinkedHashMap<>(methods));
        this.evidence = Collections.unmodifiableList(new ArrayList<>(evidence));
    }

    public static ResolvedFeature fromJson(String value) throws JSONException {
        JSONObject json = new JSONObject(value);
        JSONObject methodJson = json.getJSONObject("methods");
        Map<String, ResolvedMethod> methods = new LinkedHashMap<>();
        Iterator<String> roles = methodJson.keys();
        while (roles.hasNext()) {
            String role = roles.next();
            methods.put(role, ResolvedMethod.fromJson(methodJson.getJSONObject(role).toString()));
        }
        JSONArray evidenceJson = json.optJSONArray("evidence");
        List<String> evidence = new ArrayList<>();
        if (evidenceJson != null) {
            for (int i = 0; i < evidenceJson.length(); i++) {
                evidence.add(evidenceJson.getString(i));
            }
        }
        return new ResolvedFeature(json.getString("feature"), methods, evidence);
    }

    public String toJson() throws JSONException {
        JSONObject json = new JSONObject();
        json.put("feature", featureId);
        JSONObject methodJson = new JSONObject();
        for (Map.Entry<String, ResolvedMethod> entry : methods.entrySet()) {
            methodJson.put(entry.getKey(), new JSONObject(entry.getValue().toJson()));
        }
        json.put("methods", methodJson);
        json.put("evidence", new JSONArray(evidence));
        return json.toString();
    }

    public String canonicalKey() {
        StringBuilder key = new StringBuilder(featureId);
        for (Map.Entry<String, ResolvedMethod> entry : new TreeMap<>(methods).entrySet()) {
            key.append('|').append(entry.getKey()).append('=').append(entry.getValue().descriptor());
        }
        return key.toString();
    }

    public String featureId() {
        return featureId;
    }

    public Map<String, ResolvedMethod> methods() {
        return methods;
    }

    public ResolvedMethod method(String role) {
        return methods.get(role);
    }

    public List<String> evidence() {
        return evidence;
    }
}
