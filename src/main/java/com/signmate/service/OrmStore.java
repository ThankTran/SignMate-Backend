package com.signmate.service;

import com.signmate.api.ApiException;
import jakarta.persistence.*;
import java.util.*;
import org.springframework.stereotype.Repository;

/** Shared, parameterized JPA operations; all mutations run in service transactions. */
@Repository
public class OrmStore {

    @PersistenceContext
    private EntityManager em;

    public <T> T save(T entity) {
        em.persist(entity);

        return entity;
    }

    public <T> T get(Class<T> type, Object id) {
        T entity = em.find(type, id);

        if (entity == null) {
            throw ApiException.missing(type.getSimpleName());
        }

        return type.cast(org.hibernate.Hibernate.unproxy(entity));
    }

    public <T> T lock(Class<T> type, Object id) {
        T entity = em.find(type, id, LockModeType.PESSIMISTIC_WRITE);

        if (entity == null) {
            throw ApiException.missing(type.getSimpleName());
        }

        return type.cast(org.hibernate.Hibernate.unproxy(entity));
    }

    public void refresh(Object entity) {
        em.refresh(entity);
    }

    public void remove(Object entity) {
        em.remove(entity);
    }

    public void flush() {
        em.flush();
    }

    @SuppressWarnings("unchecked")
    public <T> List<T> nativeLocked(Class<T> type, String sql, Map<String, ?> params) {
        em.flush();
        Query query = em.createNativeQuery(sql, type);

        params.forEach(query::setParameter);

        return query.getResultList();
    }

    public int update(String jpql, Map<String, ?> params) {
        em.flush();
        Query query = em.createQuery(jpql);

        params.forEach(query::setParameter);

        return query.executeUpdate();
    }

    public <T> List<T> list(Class<T> type, String jpql, Map<String, ?> params, int limit) {
        TypedQuery<T> query = em.createQuery(jpql, type);

        params.forEach(query::setParameter);

        return query
            .setMaxResults(limit)
            .getResultList()
            .stream()
            .map((value) ->
                value != null && type.isAnnotationPresent(Entity.class)
                    ? type.cast(org.hibernate.Hibernate.unproxy(value))
                    : value
            )
            .toList();
    }

    public <T> Optional<T> one(Class<T> type, String jpql, Map<String, ?> params) {
        return list(type, jpql, params, 1).stream().filter(Objects::nonNull).findFirst();
    }

    public long count(String jpql, Map<String, ?> params) {
        return one(Long.class, jpql, params).orElse(0L);
    }
}
