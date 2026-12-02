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
        try(PreparedStatement sql=connection.prepareStatement("INSERT INTO secret_group(id,name,organizer_name,event_date,min_gift_amount,max_gift_amount,password_hash,status,created_at) VALUES(?,?,?,CURRENT_DATE,?,?,?,'OPEN',CURRENT_TIMESTAMP)")) {
            sql.setObject(1,UUID.randomUUID()); sql.setString(2,"Grupo sintético"); sql.setString(3,"Ana");
            sql.setBigDecimal(4,min==null?null:new java.math.BigDecimal(min));
            sql.setBigDecimal(5,max==null?null:new java.math.BigDecimal(max));
            sql.setString(6,"hash-sintetico"); sql.executeUpdate();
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
    @Test void previousV1IsRejectedByChecksumWithoutRepairingCleaningOrChangingData() throws Exception {
        String url=database(); Path folder=Files.createTempDirectory("noel-legacy-migration-");
        Path migration=folder.resolve("V1__initial_schema.sql");
        try {
            try(var resource=getClass().getResourceAsStream("/legacy/initial-schema-before-mel.sql")) { Files.copy(resource,migration); }
            Flyway.configure().dataSource(url,"sa","").locations("filesystem:"+folder).load().migrate();
            UUID id=UUID.randomUUID();
            try(Connection c=DriverManager.getConnection(url,"sa",""); PreparedStatement s=c.prepareStatement("INSERT INTO secret_group(id,name,organizer_name,event_date,location,gift_amount,password_hash,status,created_at) VALUES(?,'Grupo anterior','Ana',CURRENT_DATE,'Local anterior',100,'hash-anterior','OPEN',CURRENT_TIMESTAMP)")) {
                s.setObject(1,id); s.executeUpdate();
            }
            assertThatThrownBy(()->current(url).migrate()).isInstanceOf(FlywayValidateException.class).hasMessageContaining("checksum mismatch");
            try(Connection c=DriverManager.getConnection(url,"sa",""); ResultSet rows=c.createStatement().executeQuery("SELECT location,gift_amount,password_hash FROM secret_group")) {
                assertThat(rows.next()).isTrue(); assertThat(rows.getString(1)).isEqualTo("Local anterior");
                assertThat(rows.getBigDecimal(2)).isEqualByComparingTo("100"); assertThat(rows.getString(3)).isEqualTo("hash-anterior");
                assertThat(rows.next()).isFalse();
            }
        } finally { Files.deleteIfExists(migration); Files.deleteIfExists(folder); }
    }
}
