package dev.knowledgegraph.note.infrastructure;

import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

/** 수집이나 요청 처리가 시작되기 전에 유일성 제약과 변경 번호를 준비한다. 여러 번 실행해도 결과가 같다. */
@Component
class Neo4jSchema implements InitializingBean {

    private final Driver driver;

    Neo4jSchema(Driver driver) {
        this.driver = driver;
    }

    @Override
    public void afterPropertiesSet() {
        try (Session session = driver.session()) {
            Neo4jNoteRepository.schema().forEach(statement -> session.run(statement).consume());
            session.run("""
                    MERGE (f:Feed {id: 'changes'})
                    ON CREATE SET f.epoch = randomUUID(), f.last = 0
                    """).consume();
        }
    }
}
