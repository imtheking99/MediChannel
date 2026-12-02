package lk.medichannel;

import jakarta.persistence.*;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
class Store {

  @PersistenceContext
  EntityManager em;

  private Query bind(Query q, Object... args) {
    for (int i = 0; i < args.length; i++) q.setParameter(i + 1, args[i]);
    return q;
  }

  List<Map<String, Object>> rows(String sql, Object... args) {
    @SuppressWarnings("unchecked")
    List<Tuple> tuples = bind(
      em.createNativeQuery(sql, Tuple.class),
      args
    ).getResultList();
    return tuples
      .stream()
      .map(t -> {
        Map<String, Object> row = new LinkedHashMap<>();
        for (var e : t.getElements()) row.put(e.getAlias(), t.get(e));
        return row;
      })
      .toList();
  }

  Map<String, Object> one(String sql, Object... args) {
    return rows(sql, args)
      .stream()
      .findFirst()
      .orElseThrow(() -> Fault.missing());
  }

  int run(String sql, Object... args) {
    return bind(em.createNativeQuery(sql), args).executeUpdate();
  }

  long id(String sql, Object... args) {
    return ((Number) one(sql, args).get("id")).longValue();
  }

  Account account(long id) {
    return em.find(Account.class, id);
  }
}
