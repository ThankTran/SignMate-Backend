package db.migration;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.*;
import java.util.*;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

public class V10__ApprovedVslAndBalancedOptions extends BaseJavaMigration {

    private final ObjectMapper json = new ObjectMapper();
    private final TypeReference<List<Map<String, Object>>> listType = new TypeReference<>() {};

    public void migrate(Context context) throws Exception {
        Connection db = context.getConnection();
        Map<Long, Map<String, Object>> original = new HashMap<>();

        try (
            var statement = db.createStatement();
            var rows = statement.executeQuery(
                "select id,prompt,video_url,options_json from questions"
            )
        ) {
            while (rows.next()) {
                original.put(
                    rows.getLong(1),
                    Map.of(
                        "id",
                        rows.getLong(1),
                        "prompt",
                        rows.getString(2),
                        "videoUrl",
                        rows.getString(3),
                        "options",
                        json.readValue(rows.getString(4), listType)
                    )
                );
            }
        }

        // Preserve the exact option labels/media used in historical quiz attempts.
        try (
            var statement = db.createStatement();
            var rows = statement.executeQuery("select id,review_json from quiz_attempts");
            var update = db.prepareStatement("update quiz_attempts set review_json=? where id=?")
        ) {
            while (rows.next()) {
                List<Map<String, Object>> review = json.readValue(rows.getString(2), listType);

                for (var row : review) {
                    Object id = row.get("id");

                    if (id instanceof Number number && original.containsKey(number.longValue())) {
                        row.put("question", original.get(number.longValue()));
                    }
                }

                update.setString(1, json.writeValueAsString(review));
                update.setObject(2, rows.getObject(1));
                update.executeUpdate();
            }
        }

        String[] labels = { "Chữ A", "Chữ B", "Chữ C", "Chữ D", "Số 0", "Số 1", "Số 2", "Số 3" };
        String[] videos = {
            "D0489",
            "D0492",
            "D0493",
            "D0494",
            "D0529",
            "D0530",
            "D0531",
            "D0532"
        };

        try (
            var statement = db.createStatement();
            var rows = statement.executeQuery(
                "select id,lesson_id,position,title,correct_option,options_json,explanation from questions order by id"
            );
            var update = db.prepareStatement(
                "update questions set title=?,video_url=?,options_json=?,correct_option=?,explanation=?,content_status=? where id=?"
            )
        ) {
            int index = 0;

            while (rows.next()) {
                long id = rows.getLong(1);
                int position = rows.getInt(3);
                String title = rows.getString(4);
                List<Map<String, Object>> options = json.readValue(rows.getString(6), listType);
                String media = (String) original.get(id).get("videoUrl");
                String status = rows.getString(7);
                int target = index++ % 4;

                if (rows.getLong(2) == 1 && position >= 1 && position <= 8) {
                    title = labels[position - 1];
                    media = "/videos/vsl/" + videos[position - 1] + ".mp4";
                    target = (position - 1) % 4;
                    options = new ArrayList<>();
                    int offset = position <= 4 ? 0 : 4;

                    for (int i = 0; i < 4; i++) {
                        options.add(
                            new LinkedHashMap<>(
                                Map.of(
                                    "title",
                                    labels[offset + i],
                                    "caption",
                                    labels[offset + i],
                                    "desc",
                                    labels[offset + i],
                                    "icon",
                                    "hand"
                                )
                            )
                        );
                    }

                    status =
                        "Kaggle VSL labels selected by content owner: A-D and 0-3; source video " +
                        videos[position - 1];
                } else {
                    String correct = rows.getString(5);
                    Map<String, Object> answer = options
                        .stream()
                        .filter((option) -> correct.equals(option.get("id")))
                        .findFirst()
                        .orElseThrow();

                    options.remove(answer);
                    options.add(target, answer);
                    // Seed URLs were placeholders; no verified video has been supplied for these lessons.
                    media = "";
                    status = "MISSING_VIDEO; original editorial note: " + status;
                }

                for (int i = 0; i < options.size(); i++) {
                    String key = String.valueOf((char) ('A' + i));

                    options.get(i).put("id", key);
                    options.get(i).put("key", key);
                }

                update.setString(1, title);
                update.setString(2, media);
                update.setString(3, json.writeValueAsString(options));
                update.setString(4, String.valueOf((char) ('A' + target)));
                update.setString(
                    5,
                    "Ký hiệu trong video là " +
                        title +
                        ". Hãy quan sát hình dạng bàn tay, hướng lòng bàn tay và chuyển động khi xem lại."
                );
                update.setString(6, status);
                update.setLong(7, id);
                update.executeUpdate();
            }
        }

        try (var statement = db.createStatement()) {
            statement.executeUpdate("update lessons set published=true where id=1");
        }
    }
}
