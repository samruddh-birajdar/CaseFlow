import http from 'k6/http';
import {check} from 'k6';
export const options={
    scenarios:{cases:{executor:'per-vu-iterations',vus:10,iterations:10,maxDuration:'2m'}},
    thresholds:{checks:['rate==1'],http_req_failed:['rate==0']},
    noCookiesReset:true
};
const url='http://127.0.0.1:8082';
let maker,checker;
function token(user){
    return 'Bearer '+http.post(url+'/token',JSON.stringify({user}),{headers:{'Content-Type':'application/json'}}).json('token');
}
export default function(){
    if(__ITER===0){maker=token('maker');checker=token('checker');}
    const id='CASE-'+__ITER;
    for(const [action,expected] of [['create','Open'],['Review','Review'],['Resolved','Resolved']]){
        const res=http.post(url+'/api',JSON.stringify({id,action,amount:25,title:'Synthetic',note:'Confirmed'}),
            {headers:{Authorization:action==='Resolved'?checker:maker,'Content-Type':'application/json'}});
        check(res,{'correct state':r=>r.status===200&&r.json()[0].status===expected});
    }
}
