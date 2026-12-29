package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.entity.SysUser;
import com.ihomy.mapper.StoreCaseMapper;
import com.ihomy.mapper.StorePrivacyMapper;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.security.SecurityHelper;
import com.ihomy.websocket.PresenceRegistry;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.*;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

import java.io.*;
import java.nio.file.*;
import java.util.zip.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named="IHOMY_STORE_TEST_PORT",matches="[0-9]+")
class StorePrivacyDatabaseTest {
    @TempDir Path root;

    @Test void transferExportRevokeAndPurge() throws Exception {
        String url="jdbc:mysql://127.0.0.1:"+System.getenv("IHOMY_STORE_TEST_PORT")+"/ihomy_store_test";
        var ds=new UnpooledDataSource("com.mysql.cj.jdbc.Driver",url,"storetest",System.getenv("IHOMY_STORE_TEST_PASSWORD"));
        var config=new Configuration(new Environment("isolated",new JdbcTransactionFactory(),ds));
        for (String name : new String[]{"StoreCaseMapper","StorePrivacyMapper"}) {
            String xml="/mapper/"+name+".xml";
            try(var source=getClass().getResourceAsStream(xml)) {
                new XMLMapperBuilder(source,config,xml,config.getSqlFragments()).parse();
            }
        }
        try(var session=new SqlSessionFactoryBuilder().build(config).openSession(false);
            var stmt=session.getConnection().createStatement()) {
            try {
                scenario(session,stmt);
            } finally {
                // JDBC fixture inserts precede the first MyBatis write, so always force rollback.
                session.rollback(true);
            }
        }
    }

    private void verifyAssistantConsent(StoreCaseMapper cases, PrivacyAgreement agreement) {
        var principal = mock(SecurityHelper.class);
        when(principal.current()).thenReturn(new com.ihomy.security.LoginUser(88101L,"local","OWNER",88101L));
        var catalog = mock(AiConsentCatalog.class);
        var slot = new AiConsentCatalog.Slot("ASSISTANT",false);
        var target = new AiConsentCatalog.Target(1,"Local","https://example.invalid","CHAT","OPENAI",
                "https://example.invalid/v1","sample");
        when(catalog.load(eq(88101L),nullable(String.class))).thenReturn(java.util.Map.of(
                slot,target,new AiConsentCatalog.Slot("CHAT",false),target));
        var permissions = new AiConsentService(catalog,principal,cases,agreement,
                new org.springframework.mock.env.MockEnvironment());
        java.util.function.Function<String,AiConsentService.Option> option = purpose -> permissions.list().options()
                .stream().filter(o -> o.feature().equals(purpose)).findFirst().orElseThrow();
        java.util.function.BiConsumer<String,String> decide = (purpose,action) -> permissions.change(
                new AiConsentService.Change(88101,88101,purpose,false,action,option.apply(purpose).revision()));

        String sensitive = AiConsentCatalog.CONTEXT;
        assertFalse(option.apply(sensitive).canAllow());
        var batch = permissions.list().options().stream().filter(AiConsentService.Option::batchable)
                .map(o -> new AiConsentService.BatchEntry(o.feature(),o.fallback(),o.revision())).toList();
        assertEquals(2,batch.size());
        var all = new AiConsentService.AllowAll(88101,88101,batch);
        permissions.allowAll(all);
        assertEquals("ALLOWED",option.apply("CHAT").status());
        assertEquals("ASK",option.apply(sensitive).status());
        assertFalse(option.apply(sensitive).batchable());
        assertThrows(BizException.class, () -> permissions.allowAll(all));
        decide.accept(sensitive,"ALLOW");
        assertEquals("ALLOWED",option.apply(sensitive).status());
        decide.accept(sensitive,"REVOKE");
        assertEquals("REVOKED",option.apply(sensitive).status());
        assertEquals("ALLOWED",option.apply("ASSISTANT").status());
        decide.accept(sensitive,"ALLOW");
        var revoke = permissions.list().options().stream().filter(AiConsentService.Option::canRevoke)
                .map(o -> new AiConsentService.BatchEntry(o.feature(),o.fallback(),o.revision())).toList();
        assertEquals(3,revoke.size());
        var partial = new AiConsentService.RevokeAll(88101,88101,revoke.subList(0,2));
        assertThrows(BizException.class, () -> permissions.revokeAll(partial));
        assertEquals("ALLOWED",option.apply(sensitive).status());
        var withdraw = new AiConsentService.RevokeAll(88101,88101,revoke);
        permissions.revokeAll(withdraw);
        assertEquals("REVOKED",option.apply("CHAT").status());
        assertEquals("REVOKED",option.apply("ASSISTANT").status());
        assertTrue(permissions.list().options().stream().noneMatch(AiConsentService.Option::canRevoke));
        assertEquals(3,cases.mine(88101,88101).stream()
                .filter(row -> row.kind().startsWith("AI_") && "REVOKED".equals(row.state())).count());
        assertThrows(BizException.class, () -> permissions.revokeAll(withdraw));
        assertTrue(cases.mine(88101,88102).stream().noneMatch(row -> row.kind().startsWith("AI_")));
        assertTrue(cases.mine(88102,88101).stream().noneMatch(row -> row.kind().startsWith("AI_")));
    }

    private void scenario(SqlSession session,java.sql.Statement stmt) throws Exception {
        var db=session.getMapper(StorePrivacyMapper.class);
        var cases=session.getMapper(StoreCaseMapper.class);
        assertEquals("ihomy_store_test",db.databaseName());
        stmt.execute("INSERT INTO sys_family_info(id,name,owner_id) VALUES(88101,'One',88101),(88102,'Two',88101)");
        stmt.execute("INSERT INTO sys_user(id,username,password,family_id) VALUES(88101,'tester1','secret',88101),(88102,'tester2','hidden',88101)");
        stmt.execute("INSERT INTO sys_user_role(user_id,family_id,role_id) SELECT 88101,88101,id FROM sys_role WHERE role_code='OWNER'");
        stmt.execute("INSERT INTO sys_user_role(user_id,family_id,role_id) SELECT 88101,88102,id FROM sys_role WHERE role_code='OWNER'");
        stmt.execute("INSERT INTO sys_user_role(user_id,family_id,role_id) SELECT 88102,88101,id FROM sys_role WHERE role_code='MEMBER'");
        stmt.execute("INSERT INTO sys_user_role(user_id,family_id,role_id) SELECT 88102,NULL,id FROM sys_role WHERE role_code='OPS'");
        stmt.execute("INSERT INTO content_photo_album(id,name,created_by,family_id) VALUES(88101,'photos',88101,88101)");
        stmt.execute("INSERT INTO content_photo(album_id,family_id,author_id,url,deleted) VALUES(88101,88101,88101,'/files/pictures/mine.jpg',1),"
                +"(88101,88101,88101,'/files/pictures/shared.jpg',0),(88101,88101,88102,'/files/pictures/shared.jpg',0)");
        var dir=Files.createDirectory(root.resolve("pictures"));
        Files.writeString(dir.resolve("mine.jpg"),"media");
        Files.writeString(dir.resolve("mine_thumb.jpg"),"preview");
        Files.writeString(dir.resolve("shared.jpg"),"shared");
        stmt.execute("INSERT INTO family_health_sample(family_id,user_id,metric,period,start_time,value_num,unit,source,source_app,provider)"
                +" VALUES (88101,88101,'OWN','POINT',NOW(),10,'bpm','TEST','fixture','TEST'),(88101,88102,'OTHER','POINT',NOW(),11,'bpm','TEST','fixture','TEST')");
        stmt.execute("INSERT INTO sys_media_user_config(family_id,user_id,username,password) VALUES(88101,88101,'account','secret')");
        stmt.execute("INSERT INTO family_vault_item(family_id,owner_id,name,password_enc,visibility) VALUES"
                +"(88101,88101,'secret','secret','PRIVATE'),(88101,88101,'shared','secret','FAMILY')");
        String version=StoreService.VERSION;
        var agreement = new PrivacyAgreement(db,cases,false,"",0);
        assertEquals("PRIVACY",agreement.accessState(88101,88101L));
        cases.save(new StoreCaseMapper.Entry(0,"PRIVACY",0,88101,0,"ACTIVE","previous"));
        assertFalse(agreement.accepted(88101));
        assertEquals("PRIVACY",agreement.accessState(88101,88101L));
        agreement.record(88101);
        assertTrue(agreement.accepted(88101));
        assertFalse(new PrivacyAgreement(db,cases,false,"",7).accepted(88101));
        assertFalse(new PrivacyAgreement(db,cases,false,"new-region",0).accepted(88101));
        assertEquals("ACTIVE",agreement.accessState(88101,88102L));
        assertEquals("PRIVACY",agreement.accessState(88102,88101L));
        agreement.record(88102);
        assertEquals("ACTIVE",agreement.accessState(88101,88101L));
        assertNull(agreement.accessState(88109,88101L));
        stmt.execute("UPDATE sys_user SET birthday=CURDATE() WHERE id=88102");
        db.record("VERIFIED",88101,88101,0,0,"ADULT",version);
        db.record("CONSENT",88102,88101,0,0,"ACTIVE",version);
        assertEquals("GUARDIAN",agreement.accessState(88102,88101L));
        db.record("GUARDIAN",88101,88101,88102,0,"APPROVED",version);
        assertEquals("ACTIVE",agreement.accessState(88102,88101L));
        assertEquals(1,db.endGuardianship(88102,88101));
        assertEquals("GUARDIAN",agreement.accessState(88102,88101L));
        stmt.execute("UPDATE sys_user SET birthday=NULL WHERE id=88102");
        db.record("VERIFIED",88102,88101,0,0,"ADULT",StoreService.VERSION);
        db.record("OFFER",88101,88101,88102,0,"ACCEPTED",StoreService.VERSION);
        db.record("SUSPEND",88102,0,0,501,"ACTIVE",StoreService.VERSION);
        assertTrue(db.restricted(88101).contains(88102L));
        assertTrue(db.hidden(88101,88101).contains(88102L));
        assertEquals("SUSPENDED",agreement.accessState(88102,88101L));
        assertFalse(db.readable(88102,88101,"/files/pictures/shared.jpg"));
        assertTrue(db.readable(88101,88101,"/files/pictures/shared.jpg"));
        assertEquals(1,db.revoke(88102,501));
        assertFalse(db.suspended(88102));
        assertEquals("ACTIVE",agreement.accessState(88102,88101L));
        var security=mock(SecurityHelper.class);
        when(security.currentUserId()).thenReturn(88101L);
        var users=mock(SysUserMapper.class);
        var user=new SysUser();
        user.setPassword("secret");
        when(users.selectById(88101L)).thenReturn(user);
        var passwords=mock(PasswordEncoder.class);
        when(passwords.matches("correct","secret")).thenReturn(true);
        var service=new StoreAccountService(db,cases,users,security,passwords,mock(AuthGuardService.class),
                new ObjectMapper(),mock(PresenceRegistry.class),agreement);
        ReflectionTestUtils.setField(service,"uploadDir",root.toString());
        assertEquals(2,cases.members(88101).size());
        assertEquals(2,cases.families(88101).size());
        verifyAssistantConsent(cases,agreement);
        assertTrue(db.readable(88102,88101,"/files/pictures/shared.jpg"));
        assertFalse(db.readable(88102,88102,"/files/pictures/shared.jpg"));
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        service.export("correct",bytes);
        boolean samples=false;
        int images=0;
        try(var zip=new ZipInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            ZipEntry entry;
            while((entry=zip.getNextEntry())!=null) {
                if (entry.getName().startsWith("photos/")) images++;
                String value=new String(zip.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
                if ("samples.json".equals(entry.getName())) {
                    samples=true;
                    assertTrue(value.contains("OWN"));
                    assertFalse(value.contains("OTHER"));
                }
                assertFalse(value.contains("secret") || value.contains("tester2"));
            }
        }
        assertTrue(samples);
        assertEquals(2,images);
        String preview=service.preview().get("version").toString();
        String receipt="a".repeat(64);
        assertThrows(BizException.class,()->service.request("incorrect",preview,receipt));
        service.request("correct",preview,receipt);
        service.request("correct",preview,receipt);
        assertThrows(BizException.class,()->service.request("correct",preview,"b".repeat(64)));
        assertEquals("PENDING",service.status(receipt));
        assertEquals("UNKNOWN",service.status("b".repeat(64)));
        assertFalse(db.inbox(0).isEmpty());
        var entry=cases.queue("DELETION").stream().filter(e -> e.actorId()==88101).findFirst().orElseThrow();
        db.cancelInvites(88101);
        cases.cancelOffers(88101,88101);
        assertThrows(BizException.class,()->service.execute(entry));
        cases.save(new StoreCaseMapper.Entry(0,"OFFER",88101,88101,88102,"ACCEPTED",StoreService.VERSION));
        cases.save(new StoreCaseMapper.Entry(0,"DELETION",0,88101,0,"CANCELLED",StoreService.VERSION));
        service.request("correct",service.preview().get("version").toString(),receipt);
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.execute(cases.lock(entry.id()));
            assertNull(cases.lockUser(88101));
        assertTrue(cases.mine(88101,88101).stream().noneMatch(row -> row.kind().startsWith("AI_")));
            assertNull(agreement.accessState(88101,88101L));
            try(var rs=stmt.executeQuery("SELECT (SELECT COUNT(*) FROM family_health_sample WHERE user_id=88101),"
                    +"(SELECT COUNT(*) FROM family_health_sample WHERE user_id=88102),"
                    +"(SELECT COUNT(*) FROM sys_media_user_config WHERE user_id=88101),"
                    +"(SELECT COUNT(*) FROM family_vault_item WHERE owner_id=88101 AND visibility='PRIVATE'),"
                    +"(SELECT COUNT(*) FROM family_vault_item WHERE owner_id=88101 AND visibility='FAMILY')")) {
                assertTrue(rs.next());
                assertEquals(0,rs.getInt(1));
                assertEquals(1,rs.getInt(2));
                assertEquals(0,rs.getInt(3));
                assertEquals(0,rs.getInt(4));
                assertEquals(1,rs.getInt(5));
            }
            assertNotNull(cases.lockUser(88102));
            assertEquals(88102L,db.ownerId(88101));
            assertNull(db.ownerId(88102));
            assertEquals("OWNER",cases.members(88101).getFirst().role());
            assertEquals("RETRY",service.status(receipt));
            assertTrue(db.jobs().contains(88101L));
            assertTrue(Files.exists(dir.resolve("mine.jpg")));
            service.finish(88101);
            service.finish(88101);
            assertEquals("COMPLETED",service.status(receipt));
            assertTrue(Files.exists(dir.resolve("shared.jpg")));
            assertFalse(Files.exists(dir.resolve("mine.jpg")));
            assertFalse(Files.exists(dir.resolve("mine_thumb.jpg")));
            assertTrue(db.media(88101).isEmpty());
            assertEquals(1,db.media(88102).size());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
