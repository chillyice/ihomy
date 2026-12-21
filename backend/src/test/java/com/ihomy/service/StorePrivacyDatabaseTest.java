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
            var db=session.getMapper(StorePrivacyMapper.class);
            var cases=session.getMapper(StoreCaseMapper.class);
            assertEquals("ihomy_store_test",db.databaseName());
            stmt.execute("INSERT INTO sys_family_info(id,name,owner_id) VALUES(88101,'One',88101),(88102,'Two',88101)");
            stmt.execute("INSERT INTO sys_user(id,username,password,family_id) VALUES(88101,'tester1','secret',88101),(88102,'tester2','hidden',88101)");
            stmt.execute("INSERT INTO sys_user_role(user_id,family_id,role_id) SELECT 88101,88101,id FROM sys_role WHERE role_code='OWNER'");
            stmt.execute("INSERT INTO sys_user_role(user_id,family_id,role_id) SELECT 88101,88102,id FROM sys_role WHERE role_code='OWNER'");
            stmt.execute("INSERT INTO sys_user_role(user_id,family_id,role_id) SELECT 88102,88101,id FROM sys_role WHERE role_code='MEMBER'");
            stmt.execute("INSERT INTO content_photo_album(id,name,created_by,family_id) VALUES(88101,'photos',88101,88101)");
            stmt.execute("INSERT INTO content_photo(album_id,family_id,author_id,url,deleted) VALUES(88101,88101,88101,'/files/pictures/mine.jpg',1),"
                    +"(88101,88101,88101,'/files/pictures/shared.jpg',0),(88101,88101,88102,'/files/pictures/shared.jpg',0)");
            var dir=Files.createDirectory(root.resolve("pictures"));
            Files.writeString(dir.resolve("mine.jpg"),"media");
            Files.writeString(dir.resolve("mine_thumb.jpg"),"preview");
            Files.writeString(dir.resolve("shared.jpg"),"shared");
            db.record("VERIFIED",88102,88101,0,0,"ADULT",StoreService.VERSION);
            db.record("OFFER",88101,88101,88102,0,"ACCEPTED",StoreService.VERSION);
            db.record("SUSPEND",88102,0,0,501,"ACTIVE",StoreService.VERSION);
            assertTrue(db.restricted(88101).contains(88102L));
            assertFalse(db.readable(88102,88101,"/files/pictures/shared.jpg"));
            assertTrue(db.readable(88101,88101,"/files/pictures/shared.jpg"));
            assertEquals(1,db.revoke(88102,501));
            assertFalse(db.suspended(88102));
            db.record("GUARDIAN",88101,88101,88102,0,"APPROVED",StoreService.VERSION);
            assertEquals(1,db.endGuardianship(88102,88101));
            var security=mock(SecurityHelper.class);
            when(security.currentUserId()).thenReturn(88101L);
            var users=mock(SysUserMapper.class);
            var user=new SysUser();
            user.setPassword("secret");
            when(users.selectById(88101L)).thenReturn(user);
            var passwords=mock(PasswordEncoder.class);
            when(passwords.matches("correct","secret")).thenReturn(true);
            var service=new StoreAccountService(db,cases,users,security,passwords,mock(AuthGuardService.class),
                    new ObjectMapper(),mock(PresenceRegistry.class));
            ReflectionTestUtils.setField(service,"uploadDir",root.toString());
            assertEquals(2,cases.members(88101).size());
            assertEquals(2,cases.families(88101).size());
            assertTrue(db.readable(88102,88101,"/files/pictures/shared.jpg"));
            assertFalse(db.readable(88102,88102,"/files/pictures/shared.jpg"));
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            service.export("correct",bytes);
            int images=0;
            try(var zip=new ZipInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                ZipEntry entry;
                while((entry=zip.getNextEntry())!=null) {
                    if (entry.getName().startsWith("photos/")) images++;
                    String value=new String(zip.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
                    assertFalse(value.contains("secret") || value.contains("tester2"));
                }
            }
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
                session.rollback(true);
            }
        }
    }
}
