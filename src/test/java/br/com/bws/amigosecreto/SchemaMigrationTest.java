package br.com.bws.amigosecreto;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.exception.FlywayValidateException;
import org.junit.jupiter.api.Test;
import java.nio.file.*;
import java.sql.*;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

class SchemaMigrationTest {
    private String database() { return "jdbc:h2:mem:migration-"+UUID.randomUUID()+";DB_CLOSE_DELAY=-1"; }
    private Flyway current(String url) { return Flyway.configure().dataSource(url,"sa","").locations("classpath:db/migration").load(); }
    private void insert(Connection connection,String min,String max) throws SQLException {
        UUID user=UUID.randomUUID();
        try(PreparedStatement sql=connection.prepareStatement("INSERT INTO app_user(id,name,email,password_hash,created_at) VALUES(?,'Ana',?,'synthetic',CURRENT_TIMESTAMP)")) {
            sql.setObject(1,user); sql.setString(2,user+"@example.test"); sql.executeUpdate();
        }
        try(PreparedStatement sql=connection.prepareStatement("INSERT INTO secret_group(id,name,organizer_id,event_date,min_gift_amount,max_gift_amount,status,created_at) VALUES(?,?,?,CURRENT_DATE,?,?,'OPEN',CURRENT_TIMESTAMP)")) {
            sql.setObject(1,UUID.randomUUID()); sql.setString(2,"Grupo sintético"); sql.setObject(3,user);
            sql.setBigDecimal(4,min==null?null:new java.math.BigDecimal(min)); sql.setBigDecimal(5,max==null?null:new java.math.BigDecimal(max)); sql.executeUpdate();
        }
    }
    @Test void freshV1AndDatabaseConstraintsSupportEveryOptionalRangeCombination() throws Exception {
        String url=database(); assertThat(current(url).migrate().migrationsExecuted).isEqualTo(1);
        try(Connection connection=DriverManager.getConnection(url,"sa","")) {
            insert(connection,null,null); insert(connection,"0.01",null); insert(connection,null,"50.50");
            insert(connection,"50","50"); insert(connection,"50","100"); insert(connection,"9999999999.99","9999999999.99");
            for(String[] invalid:new String[][]{{"0",null},{null,"0"},{"-1",null},{null,"-1"},{"2","1"}})
                assertThatThrownBy(()->insert(connection,invalid[0],invalid[1])).isInstanceOf(SQLException.class);
            for(String column:new String[]{"MIN_GIFT_AMOUNT","MAX_GIFT_AMOUNT"}) {
                try(ResultSet metadata=connection.getMetaData().getColumns(null,"PUBLIC","SECRET_GROUP",column)) {
                    assertThat(metadata.next()).isTrue(); assertThat(metadata.getInt("COLUMN_SIZE")).isEqualTo(12);
                    assertThat(metadata.getInt("DECIMAL_DIGITS")).isEqualTo(2); assertThat(metadata.getInt("NULLABLE")).isEqualTo(DatabaseMetaData.columnNullable);
                }
            }
            try(ResultSet column=connection.getMetaData().getColumns(null,"PUBLIC","SECRET_GROUP","ADDRESS")) {
                assertThat(column.next()).isTrue(); assertThat(column.getInt("COLUMN_SIZE")).isEqualTo(1000);
            }
            try(ResultSet old=connection.getMetaData().getColumns(null,"PUBLIC","SECRET_GROUP","GIFT_AMOUNT")) { assertThat(old.next()).isFalse(); }
        }
        assertThat(current(url).migrate().migrationsExecuted).isZero();
    }
    @Test void restartingOnTheRemodeledSchemaKeepsExistingGroupAndAddress() throws Exception {
        String url=database(); current(url).migrate();
        try(Connection c=DriverManager.getConnection(url,"sa","")) {
            insert(c,"50","100"); c.createStatement().executeUpdate("UPDATE secret_group SET location='Local preservado', address='Endereço preservado'");
        }
        current(url).validate(); assertThat(current(url).migrate().migrationsExecuted).isZero();
        try(Connection c=DriverManager.getConnection(url,"sa",""); ResultSet rows=c.createStatement().executeQuery("SELECT location,address,min_gift_amount,max_gift_amount FROM secret_group")) {
            assertThat(rows.next()).isTrue(); assertThat(rows.getString(1)).isEqualTo("Local preservado");
            assertThat(rows.getString(2)).isEqualTo("Endereço preservado");
            assertThat(rows.getBigDecimal(3)).isEqualByComparingTo("50"); assertThat(rows.getBigDecimal(4)).isEqualByComparingTo("100");
            assertThat(rows.next()).isFalse();
        }
    }
    @Test void identitySessionAndDrawConstraintsEnforceUniquenessAndReferentialScope() throws Exception {
        String url=database(); current(url).migrate();
        try(Connection c=DriverManager.getConnection(url,"sa","")) {
            UUID user=UUID.randomUUID(),other=UUID.randomUUID(),group=UUID.randomUUID(),second=UUID.randomUUID();
            var sql=c.createStatement();
            sql.executeUpdate("INSERT INTO app_user VALUES('"+user+"','Ana','ana@example.test','hash',CURRENT_TIMESTAMP)");
            assertThatThrownBy(()->sql.executeUpdate("INSERT INTO app_user VALUES('"+other+"','Bruna','ana@example.test','hash',CURRENT_TIMESTAMP)")).isInstanceOf(SQLException.class);
            assertThatThrownBy(()->sql.executeUpdate("INSERT INTO app_user VALUES('"+other+"','Bruna','ANA@example.test','hash',CURRENT_TIMESTAMP)")).isInstanceOf(SQLException.class);
            sql.executeUpdate("INSERT INTO app_user VALUES('"+other+"','Bruna','bruna@example.test','hash',CURRENT_TIMESTAMP)");
            for(UUID id:java.util.List.of(group,second)) sql.executeUpdate("INSERT INTO secret_group(id,name,organizer_id,event_date,status,created_at) VALUES('"+id+"','Grupo','"+user+"',CURRENT_DATE,'OPEN',CURRENT_TIMESTAMP)");
            sql.executeUpdate("INSERT INTO participant(id,group_id,user_id,created_at) VALUES(1,'"+group+"','"+user+"',CURRENT_TIMESTAMP)");
            assertThatThrownBy(()->sql.executeUpdate("INSERT INTO participant(group_id,user_id,created_at) VALUES('"+group+"','"+user+"',CURRENT_TIMESTAMP)")).isInstanceOf(SQLException.class);
            assertThatThrownBy(()->sql.executeUpdate("INSERT INTO participant(group_id,user_id,created_at) VALUES('"+group+"','"+UUID.randomUUID()+"',CURRENT_TIMESTAMP)")).isInstanceOf(SQLException.class);
            sql.executeUpdate("INSERT INTO participant(id,group_id,user_id,created_at) VALUES(100,'"+second+"','"+other+"',CURRENT_TIMESTAMP)");
            for(String table:java.util.List.of("draw_restriction","draw_result")) {
                assertThatThrownBy(()->sql.executeUpdate("INSERT INTO "+table+"(group_id,source_id,target_id) VALUES('"+group+"',1,100)")).isInstanceOf(SQLException.class);
                assertThatThrownBy(()->sql.executeUpdate("INSERT INTO "+table+"(group_id,source_id,target_id) VALUES('"+group+"',1,1)")).isInstanceOf(SQLException.class);
            }
            sql.executeUpdate("INSERT INTO user_session(user_id,token_hash,created_at,expires_at) VALUES('"+user+"','hash',CURRENT_TIMESTAMP,DATEADD('DAY',30,CURRENT_TIMESTAMP))");
            assertThatThrownBy(()->sql.executeUpdate("INSERT INTO user_session(user_id,token_hash,created_at,expires_at) VALUES('"+user+"','hash',CURRENT_TIMESTAMP,DATEADD('DAY',1,CURRENT_TIMESTAMP))")).isInstanceOf(SQLException.class);
            assertThatThrownBy(()->sql.executeUpdate("INSERT INTO user_session(user_id,token_hash,created_at,expires_at) VALUES('"+user+"','other',CURRENT_TIMESTAMP,DATEADD('DAY',31,CURRENT_TIMESTAMP))")).isInstanceOf(SQLException.class);
            assertThatThrownBy(()->sql.executeUpdate("DELETE FROM app_user WHERE id='"+user+"'")).isInstanceOf(SQLException.class);
            try(ResultSet tables=c.getMetaData().getTables(null,"PUBLIC","ADMIN_SESSION",null)) { assertThat(tables.next()).isFalse(); }
            for(String column:java.util.List.of("TOKEN_HASH","NAME")) try(ResultSet cols=c.getMetaData().getColumns(null,"PUBLIC","PARTICIPANT",column)) { assertThat(cols.next()).isFalse(); }
        }
    }
    @Test void previousV1IsRejectedByChecksumWithoutRepairingCleaningOrChangingData() throws Exception {
        String url=database(); Path folder=Files.createTempDirectory("noel-legacy-migration-");
        Path migration=folder.resolve("V1__initial_schema.sql");
        try {
            try(var resource=getClass().getResourceAsStream("/legacy/initial-schema-before-auth.sql")) { Files.copy(resource,migration); }
            Flyway.configure().dataSource(url,"sa","").locations("filesystem:"+folder).load().migrate();
            UUID id=UUID.randomUUID();
            try(Connection c=DriverManager.getConnection(url,"sa",""); PreparedStatement s=c.prepareStatement("INSERT INTO secret_group(id,name,organizer_name,event_date,location,min_gift_amount,password_hash,status,created_at) VALUES(?,'Grupo anterior','Ana',CURRENT_DATE,'Local anterior',100,'hash-anterior','OPEN',CURRENT_TIMESTAMP)")) {
                s.setObject(1,id); s.executeUpdate();
            }
            assertThatThrownBy(()->current(url).migrate()).isInstanceOf(FlywayValidateException.class).hasMessageContaining("checksum mismatch");
            try(Connection c=DriverManager.getConnection(url,"sa",""); ResultSet rows=c.createStatement().executeQuery("SELECT location,min_gift_amount,password_hash FROM secret_group")) {
                assertThat(rows.next()).isTrue(); assertThat(rows.getString(1)).isEqualTo("Local anterior");
                assertThat(rows.getBigDecimal(2)).isEqualByComparingTo("100"); assertThat(rows.getString(3)).isEqualTo("hash-anterior");
                assertThat(rows.next()).isFalse();
            }
        } finally { Files.deleteIfExists(migration); Files.deleteIfExists(folder); }
    }
}
