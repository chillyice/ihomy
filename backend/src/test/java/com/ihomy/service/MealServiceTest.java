package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.dto.MealDTO;
import com.ihomy.dto.MealDTO.*;
import com.ihomy.entity.Recipe;
import com.ihomy.security.LoginUser;
import com.ihomy.mapper.*;
import com.ihomy.service.access.ViewerScopeResolver;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MealServiceTest {
    private final MealMapper mapper = mock(MealMapper.class);
    private final RecipeMapper recipes = mock(RecipeMapper.class);
    private final ObjectMapper json = new ObjectMapper();
    private final MealService service = new MealService(mapper, recipes, mock(SysUserMapper.class),
            mock(ItemMapper.class), mock(ItemService.class), mock(ViewerScopeResolver.class), json, mock(org.springframework.context.ApplicationEventPublisher.class));
    private final LocalDate day = LocalDate.of(2026, 12, 28);

    private LoginUser user(String role) {
        return new LoginUser(9L, "cook", role, 7L);
    }

    @Test void familyAndRole() {
        var meal = service.read(user("MEMBER"), day, "DINNER");
        assertThrows(BizException.class, () -> service.read(null, day, "DINNER"));
        assertThrows(BizException.class, () -> service.read(user("GUEST"), day, "DINNER"));
        assertThrows(BizException.class, () -> service.change(user("CHILD"), new Command(7,meal,"SAVE",null,null)));
        assertThrows(BizException.class, () -> service.change(user("OWNER"), new Command(8,meal,"SAVE",null,null)));
        assertThrows(BizException.class, () -> service.range(user("OWNER"),day,day.plusDays(31)));
    }

    @Test void nativeStepUsesRevisionAndPreservesOtherDishes() {
        var user = user("MEMBER");
        MealDTO m = service.read(user,day,"DINNER");
        m.revision = 2;
        for (long id : List.of(42L, 43L)) {
            Dish d = new Dish();
            d.id = id;
            d.recipe = new Snapshot("番茄炒蛋", "[]","[]","[{\"content\":\"切番茄\"},{\"content\":\"打蛋\"}]", null);
            m.dishes.add(d);
        }
        m.alarms.add(new Alarm("step-42-0",42,0,"另一步",0,15,0,0));
        m.alarms.add(new Alarm("step-43-0",43,0,"计时",0,120,0,0));
        when(mapper.find(7L,day,"DINNER")).thenReturn(json.writeValueAsString(m));
        when(mapper.replace(anyLong(),any(),anyString(),anyLong(),anyString(),anyString(),anyLong())).thenReturn(1);
        var stale = new Advance(7,day,"DINNER",42,0,1,1,0,45,"phone",1,List.of());
        assertEquals(409,assertThrows(BizException.class, () -> service.advance(user,stale)).getCode());
        var next = new Advance(7,day,"DINNER",42,0,1,1,0,45,"phone",2,List.of(1,1,2));
        var result = service.advance(user,next);
        assertEquals(3,result.revision);
        assertEquals(1,result.dishes.getFirst().step);
        assertEquals(3,result.alarms.size());
        assertTrue(result.alarms.stream().anyMatch(a -> a.id().equals("step-42-0") && a.left()==15));
        assertEquals("phone",result.primaryDevice);
        assertEquals(42L,result.activeDish);
        assertEquals(List.of(1,2),result.dishes.getFirst().prepared);
        result.alarms = List.of(new Alarm("hot",42,0,"计时",System.currentTimeMillis()+60000,0,0,0));
        when(mapper.find(7L,day,"DINNER")).thenReturn(json.writeValueAsString(result));
        result.primaryDevice = "tablet";
        assertThrows(BizException.class, () -> service.change(user,new Command(7,result,"SAVE",null,null,"tablet",false)));
        assertEquals("tablet",service.change(user,new Command(7,result,"SAVE",null,null,"tablet",true)).primaryDevice);
    }

    @Test void cannotSupplyForeignSnapshot() {
        var meal = service.read(user("OWNER"),day,"LUNCH");
        Dish dish = new Dish();
        dish.id = 8;
        dish.recipe = new Snapshot("伪造",null,null,null,null);
        meal.dishes.add(dish);
        assertThrows(BizException.class, () -> service.change(user("OWNER"),new Command(7,meal,"SAVE",null,null)));
    }

    @Test void freezesRecipeAndRejectsStaleWrite() {
        var u = user("MEMBER");
        MealDTO m = service.read(u,day,"DINNER");
        Recipe recipe = new Recipe();
        recipe.setFamilyId(7L);
        recipe.setId(42L);
        recipe.setName("番茄炒蛋");
        recipe.setSteps("[{\"content\":\"切番茄\"}]");
        when(recipes.selectBatchIds(anyCollection())).thenReturn(List.of(recipe));
        when(mapper.insert(anyLong(),any(),anyString(),anyString(),anyString(),anyLong())).thenReturn(1);
        Dish d = new Dish();
        d.id = 42;
        m.dishes.add(d);
        var saved = service.change(u, new Command(7,m,"SAVE",null,null));
        assertEquals(1,saved.revision);
        when(mapper.find(7L,day,"DINNER")).thenReturn(json.writeValueAsString(saved));
        assertEquals("番茄炒蛋",service.read(u,day,"DINNER").dishes.getFirst().recipe.name());
        saved.revision = 0;
        var error = assertThrows(BizException.class, () -> service.change(u,new Command(7,saved,"SAVE",null,null)));
        assertEquals(409,error.getCode());
    }
}
