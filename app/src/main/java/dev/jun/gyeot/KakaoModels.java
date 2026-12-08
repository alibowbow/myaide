package dev.jun.gyeot;

import dev.jun.gyeot.core.MainRequest;
import dev.jun.gyeot.core.TeamPlan;
import dev.jun.gyeot.core.WorkBook;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;

/** Both the desk and its phone controller use the same provider catalogs and transport as main chat. */
final class KakaoModels {
    private KakaoModels() {}
    record Choice(String engine, String id, String name) {
        String label() { return WorkBook.author(engine) + " · " + name; }
        boolean matches(String query) {
            return (label()+" "+id).toLowerCase(Locale.ROOT).contains(query.strip().toLowerCase(Locale.ROOT));
        }
    }
    static List<Choice> catalog(AppStore store) {
        var scope=ScopedModels.kakao(store);
        var roster=new TeamRoster(store,scope);
        var choices=new ArrayList<Choice>();
        for (String engine : TeamPlan.ENGINES) {
            var seen=new LinkedHashSet<String>();
            JSONArray catalog=roster.catalog(engine);
            for (int i=0; i<catalog.length(); i++) {
                JSONObject item=catalog.optJSONObject(i);
                if (item==null) continue;
                String id=item.optString("id").strip();
                if (!id.isEmpty() && seen.add(id)) {
                    String name=item.optString("name").strip();
                    choices.add(new Choice(engine,id,name.isEmpty()?id:name));
                }
            }
            String selected=scope.model(engine);
            if (!selected.isEmpty() && seen.add(selected)) choices.add(new Choice(engine,selected,roster.label(engine,selected)));
        }
        return List.copyOf(choices);
    }
    record Route(String engine, String model, String label, JSONObject selection) {}
    static Route selected(AppStore store) {
        var scope=ScopedModels.kakao(store);
        var frozen=ScopedModels.frozen(store,scope.snapshot());
        String engine=frozen.engine(), model=frozen.model(engine);
        String label=model.isBlank() ? "모델 선택" : WorkBook.author(engine)+" · "+new TeamRoster(store,frozen).label(engine,model);
        return new Route(engine,model,label,new ScopedModels.Answer(engine,model,frozen,false).selection());
    }
    /** Whether this connection's client sends a JPEG photo (MainAttachments: Antigravity and Groq take words only). */
    static boolean sees(String engine) {
        return dev.jun.gyeot.core.BuddyPicture.sees(engine) && dev.jun.gyeot.core.MainAttachments.refusedBy(engine, dev.jun.gyeot.core.Jsons.arr(
            dev.jun.gyeot.core.Jsons.obj("kind", WorkBook.IMAGE, "mime", "image/jpeg"))).isEmpty();
    }
    /**
     * Who looks at a Kakao photo: the desk's model when it sees pictures; else, as 퍼레's photos (BuddyPicture.order), the main
     * chat's AI when it sees, then the free and subscription ones that see (ChatGPT, Grok) that are connected. A paid key only
     * when the user chose it for the desk or the main chat. null: no connected AI sees pictures.
     */
    static Route seeing(AppStore store) {
        Route chosen = selected(store);
        if (!chosen.model().isBlank() && store.ready(chosen.engine()) && sees(chosen.engine())) return chosen;
        var desk = ScopedModels.frozen(store, ScopedModels.kakao(store).snapshot()); var main = ScopedModels.main(store);
        for (String engine : dev.jun.gyeot.core.BuddyPicture.order(chosen.engine(), main.engine())) {
            if (!store.ready(engine) || !sees(engine)) continue;
            for (ScopedModels from : List.of(desk, main)) {
                String model = from.model(engine);
                if (model.isBlank()) continue;
                return new Route(engine, model, WorkBook.author(engine) + " · " + new TeamRoster(store, from).label(engine, model),
                    new ScopedModels.Answer(engine, model, from, false).selection());
            }
        }
        return null;
    }
    @FunctionalInterface interface Transport {
        String send(JSONObject selection, MainRequest request, Runnable guard, AtomicReference<Runnable> cancel) throws Exception;
    }
    static String send(Route route, MainRequest request, Runnable guard, AtomicReference<Runnable> cancel, Transport transport) throws Exception {
        guard.run();
        String refused=request.filesRefused(route.engine());
        if (!refused.isEmpty()) throw new IllegalArgumentException(refused);
        return transport.send(route.selection(),request,guard,cancel);
    }
    static String send(AppStore store, Route route, MainRequest request, Runnable guard, AtomicReference<Runnable> cancel) throws Exception {
        if (route.model().isBlank() || !store.ready(route.engine())) throw new IllegalStateException(route.label()+" 연결을 설정에서 확인해 주세요.");
        return send(route,request,guard,cancel,(selection,req,check,abort)->MainAdapters.send(store,selection,req,check,abort).text());
    }
}
