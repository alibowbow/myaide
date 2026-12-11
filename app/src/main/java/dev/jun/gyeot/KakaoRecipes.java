package dev.jun.gyeot;

import android.content.Intent;
import android.provider.CalendarContract;
import dev.jun.gyeot.core.KakaoChatPreview;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/** Calendar times come only from selected chat text; a missing end time stays editable in the calendar. */
final class KakaoRecipes {
    enum Recipe {
        SUMMARY("대화 분석",KakaoChatPreview.ANALYZE),
        ANSWERS("질문 모아 답장 초안","선택한 카톡에서 아직 답이 필요한 질문만 추려 한 번에 보낼 수 있는 자연스러운 한국어 답장 초안을 작성하세요. 모르거나 확정이 필요한 내용은 [확인 필요]로 남기세요. 질문이 없으면 없다고 말하세요."),
        CALENDAR("약속을 캘린더에","선택한 카톡에서 날짜가 확정된 약속만 추리세요. 각 약속은 JSON 배열 내 {title,date,time,end,place}로만 반환하세요. date는 YYYY-MM-DD, time/end는 HH:mm, 명시하지 않은 시간·장소는 빈 문자열. 날짜를 모르면 제외하고 없으면 []를 반환하세요. 발화 날짜가 주어지지 않은 '내일' 등은 임의로 환산하지 마세요.");
        final String title, instructions;
        Recipe(String title,String instructions) { this.title=title; this.instructions=instructions; }
    }
    static final String REACT_REPLY="지금 열린 방에서 마지막으로 받은 메시지를 찾아 좋아요 공감을 한 번 누른 뒤, 같은 메시지의 답장 메뉴를 열어 지정한 문구를 인용 답장으로 보내 줘.";
    record Saved(String name,String goal) {}
    private static android.content.SharedPreferences saved(android.content.Context context) {
        return context.getSharedPreferences("kakao_task_macros",android.content.Context.MODE_PRIVATE);
    }
    static List<Saved> list(android.content.Context context) {
        var entries=new ArrayList<Saved>();
        saved(context).getAll().forEach((name,value)-> { if (value instanceof String goal) entries.add(new Saved(name,goal)); });
        entries.sort(java.util.Comparator.comparing(Saved::name)); return List.copyOf(entries);
    }
    static synchronized void save(android.content.Context context,Saved original,String name,String goal) {
        String label=name.strip(), task=goal.strip();
        if (label.isEmpty() || task.isEmpty()) throw new IllegalArgumentException("이름과 카톡에서 할 일을 입력해 주세요.");
        var prefs=saved(context);
        if ((original==null || !original.name().equals(label)) && prefs.contains(label))
            throw new IllegalArgumentException("이미 같은 이름의 매크로가 있어요.");
        var edit=prefs.edit();
        if (original!=null) edit.remove(original.name());
        edit.putString(label,task).apply();
    }
    static void delete(android.content.Context context,Saved recipe) { saved(context).edit().remove(recipe.name()).apply(); }
    record Event(String title,LocalDate date,LocalTime time,LocalTime end,String place) {
        String label() { return date+" "+(time==null?"종일":time.toString())+" · "+title; }
        Intent edit(ZoneId zone) {
            ZoneId clock=time==null?java.time.ZoneOffset.UTC:zone;
            var start=date.atTime(time==null?LocalTime.MIDNIGHT:time).atZone(clock);
            Intent i=new Intent(Intent.ACTION_INSERT,CalendarContract.Events.CONTENT_URI).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(CalendarContract.Events.TITLE,title).putExtra(CalendarContract.Events.EVENT_LOCATION,place)
                .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY,time==null).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,start.toInstant().toEpochMilli());
            if (time==null || end!=null) i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME,
                (time==null?start.plusDays(1):date.atTime(end).atZone(clock)).toInstant().toEpochMilli());
            return i;
        }
    }
    static List<Event> events(String answer) throws org.json.JSONException {
        String text=answer.strip().replaceFirst("^```(?:json)?\\s*","").replaceFirst("\\s*```$","");
        var rows=new org.json.JSONArray(text);
        var events=new ArrayList<Event>();
        for (int i=0;i<rows.length();i++) {
            JSONObject row=rows.optJSONObject(i);
            if (row==null || row.optString("title").isBlank()) continue;
            try {
                var date=LocalDate.parse(row.getString("date"));
                String start=row.optString("time"), end=row.optString("end");
                var time=start.isBlank()?null:LocalTime.parse(start);
                var until=end.isBlank()?null:LocalTime.parse(end);
                events.add(new Event(row.getString("title"),date,time,until!=null && time!=null && until.isAfter(time)?until:null,row.optString("place")));
            } catch (java.time.DateTimeException | org.json.JSONException invalid) { /* Only complete, valid dates open an editor. */ }
        }
        return events;
    }
    private KakaoRecipes() {}
}
