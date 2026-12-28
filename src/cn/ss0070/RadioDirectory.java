package cn.ss0070;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class RadioDirectory {
    private static final String TAG = "BtAutoSwitch";
    private static final String ASSET_NAME = "radio_stations.tsv";
    private static final int MAX_ADDED_CITIES = 5;

    private static RadioDirectory instance;

    private static final String[] NEIGHBOR_PAIRS = {
            "北京市", "天津市", "北京市", "河北省", "天津市", "河北省",
            "河北省", "辽宁省", "河北省", "内蒙古自治区", "河北省", "山西省",
            "河北省", "河南省", "河北省", "山东省",
            "山西省", "内蒙古自治区", "山西省", "陕西省", "山西省", "河南省",
            "内蒙古自治区", "辽宁省", "内蒙古自治区", "吉林省", "内蒙古自治区", "黑龙江省",
            "内蒙古自治区", "陕西省", "内蒙古自治区", "甘肃省", "内蒙古自治区", "宁夏回族自治区",
            "辽宁省", "吉林省", "吉林省", "黑龙江省",
            "上海市", "江苏省", "上海市", "浙江省",
            "江苏省", "浙江省", "江苏省", "安徽省", "江苏省", "山东省",
            "浙江省", "安徽省", "浙江省", "江西省", "浙江省", "福建省",
            "安徽省", "江西省", "安徽省", "湖北省", "安徽省", "河南省", "安徽省", "山东省",
            "福建省", "江西省", "福建省", "广东省",
            "江西省", "湖北省", "江西省", "湖南省", "江西省", "广东省",
            "山东省", "河南省",
            "河南省", "湖北省", "河南省", "陕西省",
            "湖北省", "湖南省", "湖北省", "重庆市", "湖北省", "陕西省",
            "湖南省", "广东省", "湖南省", "广西壮族自治区", "湖南省", "贵州省", "湖南省", "重庆市",
            "广东省", "广西壮族自治区",
            "广西壮族自治区", "贵州省", "广西壮族自治区", "云南省",
            "重庆市", "四川省", "重庆市", "贵州省", "重庆市", "陕西省",
            "四川省", "贵州省", "四川省", "云南省", "四川省", "西藏自治区",
            "四川省", "青海省", "四川省", "甘肃省", "四川省", "陕西省",
            "贵州省", "云南省", "云南省", "西藏自治区",
            "西藏自治区", "青海省", "西藏自治区", "新疆维吾尔自治区",
            "陕西省", "甘肃省", "陕西省", "宁夏回族自治区",
            "甘肃省", "青海省", "甘肃省", "宁夏回族自治区", "甘肃省", "新疆维吾尔自治区",
            "青海省", "新疆维吾尔自治区",
    };

    static synchronized RadioDirectory get(Context context) {
        if (instance == null) {
            instance = new RadioDirectory(context.getApplicationContext());
        }
        return instance;
    }

    private final List<City> cities;
    private final Map<String, Set<String>> neighborsByProvince;

    private RadioDirectory(Context context) {
        Map<String, City> cityMap = new LinkedHashMap<>();
        load(context, cityMap);
        cities = Collections.unmodifiableList(new ArrayList<>(cityMap.values()));
        neighborsByProvince = buildNeighbors();
        Log.d(TAG, "radio directory loaded cities=" + cities.size());
    }

    List<RadioClient.Station> applyNames(int band, List<RadioClient.Station> stations) {
        if (stations == null || stations.isEmpty() || cities.isEmpty()) {
            return stations;
        }
        Map<Integer, String> names = resolve(band, stations);
        if (names.isEmpty()) {
            return stations;
        }
        List<RadioClient.Station> updated = new ArrayList<>(stations.size());
        boolean changed = false;
        for (RadioClient.Station station : stations) {
            String name = names.get(station.freq);
            String current = station.name != null ? station.name.trim() : "";
            if (name == null || name.length() == 0 || name.equals(current)) {
                updated.add(station);
                continue;
            }
            updated.add(new RadioClient.Station(station.band, station.freq,
                    station.favorState, station.hasDetail, station.city, name));
            changed = true;
        }
        return changed ? Collections.unmodifiableList(updated) : stations;
    }

    private Map<Integer, String> resolve(int band, List<RadioClient.Station> stations) {
        Set<Integer> observed = new LinkedHashSet<>();
        for (RadioClient.Station station : stations) {
            if (station != null && station.freq > 0) {
                observed.add(station.freq);
            }
        }
        int observedCount = observed.size();
        if (observedCount == 0) {
            return Collections.emptyMap();
        }
        int minFirst = observedCount <= 2 ? 1 : Math.max(2, observedCount / 4);
        Set<Integer> uncovered = new LinkedHashSet<>(observed);
        Map<Integer, String> resolved = new HashMap<>();
        List<City> selected = new ArrayList<>();
        Set<String> selectedProvinces = new HashSet<>();
        int minFollowing = 2;

        while (!uncovered.isEmpty() && selected.size() < MAX_ADDED_CITIES + 1) {
            City best = null;
            int bestCovered = 0;
            int bestProximity = 0;
            int bestTotal = 0;
            for (City city : cities) {
                int covered = 0;
                int total = 0;
                Map<Integer, String> names = city.bands.get(band);
                if (names == null) {
                    continue;
                }
                for (Integer freq : observed) {
                    if (names.containsKey(freq)) {
                        total++;
                        if (uncovered.contains(freq)) {
                            covered++;
                        }
                    }
                }
                if (covered == 0) {
                    continue;
                }
                int proximity = selected.isEmpty()
                        ? 0 : proximity(city.province, selectedProvinces);
                if (!selected.isEmpty() && proximity == 0) {
                    continue;
                }
                if (best == null
                        || covered > bestCovered
                        || (covered == bestCovered && proximity > bestProximity)
                        || (covered == bestCovered && proximity == bestProximity && total > bestTotal)) {
                    best = city;
                    bestCovered = covered;
                    bestProximity = proximity;
                    bestTotal = total;
                }
            }
            if (best == null) {
                break;
            }
            if (selected.isEmpty()) {
                if (bestCovered < minFirst) {
                    break;
                }
                minFollowing = Math.max(2, (bestCovered + 1) / 2);
            } else if (bestCovered < minFollowing) {
                break;
            }
            selected.add(best);
            selectedProvinces.add(best.province);
            Map<Integer, String> names = best.bands.get(band);
            List<Integer> assigned = new ArrayList<>();
            for (Integer freq : uncovered) {
                String name = names.get(freq);
                if (name != null && name.length() > 0) {
                    resolved.put(freq, name);
                    assigned.add(freq);
                }
            }
            if (assigned.isEmpty()) {
                break;
            }
            uncovered.removeAll(assigned);
        }

        if (!resolved.isEmpty()) {
            StringBuilder labels = new StringBuilder();
            for (City city : selected) {
                if (labels.length() > 0) {
                    labels.append(", ");
                }
                labels.append(city.province).append('/').append(city.city);
            }
            Log.d(TAG, "radio directory band=" + band + " observed=" + observedCount
                    + " matched=" + resolved.size() + " cities=" + labels);
        }
        return resolved;
    }

    private int proximity(String province, Set<String> selectedProvinces) {
        if (selectedProvinces.isEmpty()) {
            return 0;
        }
        if (selectedProvinces.contains(province)) {
            return 2;
        }
        for (String selected : selectedProvinces) {
            Set<String> neighbors = neighborsByProvince.get(selected);
            if (neighbors != null && neighbors.contains(province)) {
                return 1;
            }
        }
        return 0;
    }

    private void load(Context context, Map<String, City> cityMap) {
        BufferedReader reader = null;
        try {
            InputStream input = context.getAssets().open(ASSET_NAME);
            reader = new BufferedReader(new InputStreamReader(input, "UTF-8"), 8192);
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.length() == 0 || line.charAt(0) == '#') {
                    continue;
                }
                int t1 = line.indexOf('\t');
                if (t1 <= 0) {
                    continue;
                }
                int t2 = line.indexOf('\t', t1 + 1);
                if (t2 <= t1 + 1) {
                    continue;
                }
                int t3 = line.indexOf('\t', t2 + 1);
                if (t3 <= t2 + 1) {
                    continue;
                }
                int t4 = line.indexOf('\t', t3 + 1);
                if (t4 <= t3 + 1) {
                    continue;
                }
                int band;
                int freq;
                try {
                    band = Integer.parseInt(line.substring(0, t1).trim());
                    freq = Integer.parseInt(line.substring(t3 + 1, t4).trim());
                } catch (NumberFormatException e) {
                    continue;
                }
                String province = line.substring(t1 + 1, t2).trim();
                String cityName = line.substring(t2 + 1, t3).trim();
                String stationName = line.substring(t4 + 1).trim();
                if (province.length() == 0 || cityName.length() == 0
                        || stationName.length() == 0 || freq <= 0) {
                    continue;
                }
                String key = province + '\u0001' + cityName;
                City city = cityMap.get(key);
                if (city == null) {
                    city = new City(province, cityName);
                    cityMap.put(key, city);
                }
                city.put(band, freq, stationName);
            }
        } catch (Throwable t) {
            Log.w(TAG, "radio directory load failed", t);
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static Map<String, Set<String>> buildNeighbors() {
        Map<String, Set<String>> map = new HashMap<>();
        for (int i = 0; i + 1 < NEIGHBOR_PAIRS.length; i += 2) {
            String a = NEIGHBOR_PAIRS[i];
            String b = NEIGHBOR_PAIRS[i + 1];
            addNeighbor(map, a, b);
            addNeighbor(map, b, a);
        }
        return map;
    }

    private static void addNeighbor(Map<String, Set<String>> map, String province, String neighbor) {
        Set<String> set = map.get(province);
        if (set == null) {
            set = new HashSet<>();
            map.put(province, set);
        }
        set.add(neighbor);
    }

    private static final class City {
        final String province;
        final String city;
        final Map<Integer, Map<Integer, String>> bands = new HashMap<>();

        City(String province, String city) {
            this.province = province;
            this.city = city;
        }

        void put(int band, int freq, String name) {
            Map<Integer, String> names = bands.get(band);
            if (names == null) {
                names = new HashMap<>();
                bands.put(band, names);
            }
            if (!names.containsKey(freq)) {
                names.put(freq, name);
            }
        }
    }
}
